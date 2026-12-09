import Foundation
import XCTest
@testable import TaneCore

final class TaneBackendTests: XCTestCase {
    private let key = "sb_publishable_tane_contract"

    private func client(_ url: URL) throws -> TaneBackend {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [ContractHTTP.self]
        return try TaneBackend(url: url, publicKey: key, transport: URLSession(configuration: config))
    }

    func testConfigurationRejectsUnsafeEndpointsAndPrivateKeys() throws {
        for url in ["http://example.test", "https://user@example.test", "https://example.test/path", "https://example.test/?q=k"] {
            XCTAssertThrowsError(try TaneBackend(url: XCTUnwrap(URL(string: url)), publicKey: key))
        }
        let origin = try XCTUnwrap(URL(string: "https://example.test"))
        for role in ["anon", "service_role"] {
            let key = "header." + Data("{\"role\":\"\(role)\"}".utf8).base64EncodedString() + ".signature"
            if role == "anon" { XCTAssertNoThrow(try TaneBackend(url: origin, publicKey: key)) }
            else { XCTAssertThrowsError(try TaneBackend(url: origin, publicKey: key)) }
        }
        XCTAssertThrowsError(try TaneBackend(url: origin, publicKey: "sb_secret_test_only"))
    }

    func testSignInRestoreGardenAndSignOut() async throws {
        let url = try XCTUnwrap(URL(string: "https://owner-\(UUID()).example.invalid"))
        let first = try client(url)
        let initial = try await first.restoreSession()
        XCTAssertEqual(initial, .signedOut)
        let signedIn = try await first.signIn(email: "owner@example.test", password: "fixture", captchaToken: "test-challenge")
        XCTAssertEqual(signedIn, .signedIn(userID: ContractHTTP.owner))

        // Recreate the client with the same origin to exercise the real SDK Keychain storage.
        let reopened = try client(url)
        let restored = try await reopened.restoreSession()
        XCTAssertEqual(restored, signedIn)
        let garden = try await reopened.garden()
        XCTAssertEqual(garden.sites.first?.id, garden.slots.first?.siteID)
        XCTAssertEqual(garden.slots.first?.id, garden.cycles.first?.slotID)
        XCTAssertEqual(garden.cycles.first?.nickname, "Cabai")
        XCTAssertNil(garden.slots.first?.unitID)
        try await reopened.signOut()
        let ended = try await client(url).restoreSession()
        XCTAssertEqual(ended, .signedOut)
    }

    func testTOTPRequiredBeforeReadingGarden() async throws {
        let url = try XCTUnwrap(URL(string: "https://totp-\(UUID()).example.invalid"))
        let api = try client(url)
        let pending = try await api.signIn(email: "owner@example.test", password: "fixture", captchaToken: "test-challenge")
        XCTAssertEqual(pending, .needsTOTP(factorID: ContractHTTP.factor))
        do { _ = try await api.garden(); XCTFail("Garden opened before MFA") }
        catch TaneError.verificationRequired {}
        let elevated = try await api.verifyTOTP("123456")
        XCTAssertEqual(elevated, .signedIn(userID: ContractHTTP.owner))
        let garden = try await api.garden()
        XCTAssertEqual(garden.sites.count, 1)
        try await api.signOut()
    }

    func testGardenPropagatesRPCRejection() async throws {
        let url = try XCTUnwrap(URL(string: "https://reject-\(UUID()).example.invalid"))
        let api = try client(url)
        _ = try await api.signIn(email: "owner@example.test", password: "fixture", captchaToken: "test-challenge")
        do { _ = try await api.garden(); XCTFail("A rejected RPC produced a garden") }
        catch TaneError.rejected(let code) { XCTAssertEqual(code, "unauthorized") }
        try await api.signOut()
    }
}

// Intercepts only the transport. Supabase Auth, token persistence and RPC decoding run on Apple platforms.
private final class ContractHTTP: URLProtocol, @unchecked Sendable {
    static let owner = UUID(uuidString: "00000000-0000-4000-8000-000000000001")!
    static let factor = "00000000-0000-4000-8000-000000000002"
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}

    override func startLoading() {
        do {
            let url = try XCTUnwrap(request.url)
            let path = url.path
            let mfa = url.host?.lowercased().hasPrefix("totp-") == true
            let stamp = "2026-01-01T00:00:00Z"
            let factors: [[String: Any]] = mfa ? [["id": Self.factor, "factor_type": "totp", "status": "verified", "created_at": stamp, "updated_at": stamp]] : []
            let user: [String: Any] = ["id": Self.owner.uuidString, "aud": "authenticated", "email": "owner@example.test",
                                       "created_at": stamp, "updated_at": stamp, "factors": factors]
            func session(_ level: String) -> [String: Any] {
                let expiry = Int(Date().timeIntervalSince1970) + 3600
                let payload = Data("{\"aal\":\"\(level)\",\"exp\":\(expiry)}".utf8).base64EncodedString()
                    .replacingOccurrences(of: "=", with: "").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "+", with: "-")
                return ["access_token": "e30.\(payload).fixture", "token_type": "bearer", "refresh_token": "test-refresh",
                        "expires_at": expiry, "expires_in": 3600, "user": user]
            }
            XCTAssertEqual(request.value(forHTTPHeaderField: "apikey"), "sb_publishable_tane_contract")
            let response: [String: Any]
            switch path {
            case "/auth/v1/token":
                XCTAssertEqual(request.httpMethod, "POST")
                XCTAssertEqual(url.query, "grant_type=password")
                let body = try readBody()
                XCTAssertEqual((body["gotrue_meta_security"] as? [String: String])?["captcha_token"], "test-challenge")
                response = session("aal1")
            case "/auth/v1/user": response = user
            case "/auth/v1/factors/\(Self.factor)/challenge":
                response = ["id": "challenge", "type": "totp", "expires_at": Date().timeIntervalSince1970 + 60]
            case "/auth/v1/factors/\(Self.factor)/verify":
                let body = try readBody()
                XCTAssertEqual(body["code"] as? String, "123456")
                XCTAssertEqual(body["challenge_id"] as? String, "challenge")
                response = session("aal2")
            case "/rest/v1/rpc/ensure_my_account":
                response = ["ok": true, "account": ["id": Self.owner.uuidString]]
            case "/rest/v1/rpc/my_garden":
                XCTAssertTrue(request.value(forHTTPHeaderField: "Authorization")?.hasPrefix("Bearer e30.") == true)
                if url.host?.lowercased().hasPrefix("reject-") == true {
                    response = ["ok": false, "code": "unauthorized"]
                } else {
                    let site = UUID().uuidString, slot = UUID().uuidString
                    response = ["ok": true, "sites": [["id": site, "name": "Teras", "kind": "pot", "placement": "outdoor"]],
                                "slots": [["id": slot, "site_id": site, "name": "A", "share": false]],
                                "cycles": [["id": UUID().uuidString, "slot_id": slot, "species_id": 1, "plant_no": 1,
                                            "code": 1_000_001, "nickname": "Cabai", "planted_on": "2026-01-01", "shared": false]]]
                }
            case "/auth/v1/logout":
                XCTAssertEqual(url.query, "scope=local")
                response = [:]
            default: throw URLError(.unsupportedURL)
            }
            let data = try JSONSerialization.data(withJSONObject: response)
            let http = try XCTUnwrap(HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: ["Content-Type": "application/json"]))
            client?.urlProtocol(self, didReceive: http, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: data)
            client?.urlProtocolDidFinishLoading(self)
        } catch { client?.urlProtocol(self, didFailWithError: error) }
    }

    private func readBody() throws -> [String: Any] {
        var data = request.httpBody ?? Data()
        if let stream = request.httpBodyStream {
            stream.open()
            defer { stream.close() }
            var bytes = [UInt8](repeating: 0, count: 4096)
            while true {
                let count = stream.read(&bytes, maxLength: bytes.count)
                if count < 0 { throw URLError(.cannotDecodeContentData) }
                if count == 0 { break }
                data.append(contentsOf: bytes.prefix(count))
            }
        }
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }
}
