import Foundation
import Supabase

public enum AccountState: Equatable, Sendable {
    case signedOut
    case needsTOTP(factorID: String)
    case signedIn(userID: UUID)
}

public enum TaneError: Error, Equatable {
    case invalidConfiguration, invalidCredentials, invalidCode, unsupportedFactor, invalidSession
    case signInRequired, verificationRequired, operationInProgress, sessionStorageUnavailable
    case rejected(code: String)
}

/// Keep one instance per app. The actor rejects overlapping operations so a garden response
/// cannot arrive under a different account after a concurrent sign-out or sign-in.
public actor TaneBackend {
    private let client: SupabaseClient
    private var busy = false

    public init(url: URL, publicKey: String) throws {
        try self.init(url: url, publicKey: publicKey, transport: URLSession(configuration: .ephemeral))
    }

    internal init(url: URL, publicKey: String, transport: URLSession) throws {
        guard url.scheme == "https", let host = url.host, !host.isEmpty,
              url.user == nil, url.password == nil, url.query == nil, url.fragment == nil,
              url.path.isEmpty || url.path == "/", Self.isPublicKey(publicKey)
        else { throw TaneError.invalidConfiguration }

        let storage = KeychainLocalStorage(service: "Tane.auth.\(host.lowercased()):\(url.port ?? 443)")
        client = SupabaseClient(supabaseURL: url, supabaseKey: publicKey, options: .init(
            auth: .init(storage: storage, emitLocalSessionAsInitialSession: true),
            global: .init(session: transport)
        ))
    }

    private static func isPublicKey(_ key: String) -> Bool {
        guard (10...8192).contains(key.utf8.count), key.utf8.allSatisfy({ (33...126).contains($0) }) else { return false }
        if key.hasPrefix("sb_publishable_") { return key.count > "sb_publishable_".count }
        let parts = key.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 3, parts.allSatisfy({ !$0.isEmpty }) else { return false }
        var payload = parts[1].replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        payload += String(repeating: "=", count: (4 - payload.count % 4) % 4)
        guard let data = Data(base64Encoded: payload),
              let claims = try? JSONDecoder().decode(KeyClaims.self, from: data)
        else { return false }
        return claims.role == "anon"
    }

    private struct KeyClaims: Decodable { let role: String }

    public func signIn(email: String, password: String, captchaToken: String? = nil) async throws -> AccountState {
        try begin()
        defer { busy = false }
        let email = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard email.contains("@"), email.utf8.count <= 320, !password.isEmpty else { throw TaneError.invalidCredentials }
        let session = try await client.auth.signIn(email: email, password: password, captchaToken: captchaToken)
        guard client.auth.currentSession?.user.id == session.user.id else { throw TaneError.sessionStorageUnavailable }
        return try await verifiedState()
    }

    public func restoreSession() async throws -> AccountState {
        try begin()
        defer { busy = false }
        return try await verifiedState()
    }

    public func verifyTOTP(_ code: String) async throws -> AccountState {
        try begin()
        defer { busy = false }
        guard code.utf8.count == 6, code.utf8.allSatisfy({ (48...57).contains($0) }) else { throw TaneError.invalidCode }
        guard case let .needsTOTP(factorID) = try await verifiedState() else { throw TaneError.verificationRequired }
        try await client.auth.mfa.challengeAndVerify(params: .init(factorId: factorID, code: code))
        return try await verifiedState()
    }

    public func garden() async throws -> Garden {
        try begin()
        defer { busy = false }
        switch try await verifiedState() {
        case .signedOut: throw TaneError.signInRequired
        case .needsTOTP: throw TaneError.verificationRequired
        case .signedIn: break
        }
        _ = try await rpc("ensure_my_account")
        return try JSONDecoder().decode(Garden.self, from: await rpc("my_garden"))
    }

    public func signOut() async throws {
        try begin()
        defer { busy = false }
        try await client.auth.signOut(scope: .local)
    }

    private func begin() throws {
        guard !busy else { throw TaneError.operationInProgress }
        busy = true
    }

    private func verifiedState() async throws -> AccountState {
        let session: Session
        do { session = try await client.auth.session }
        catch AuthError.sessionMissing { return .signedOut }

        let user = try await client.auth.user(jwt: session.accessToken)
        guard user.id == session.user.id else { throw TaneError.invalidSession }
        let level = try await client.auth.mfa.getAuthenticatorAssuranceLevel().currentLevel
        guard level == "aal1" || level == "aal2" else { throw TaneError.invalidSession }
        let factors = (user.factors ?? []).filter { $0.status == .verified }
        if level == "aal1", !factors.isEmpty {
            guard let totp = factors.first(where: { $0.factorType == "totp" }) else { throw TaneError.unsupportedFactor }
            return .needsTOTP(factorID: totp.id)
        }
        return .signedIn(userID: user.id)
    }

    private func rpc(_ name: String) async throws -> Data {
        struct Status: Decodable { let ok: Bool; let code: String? }
        let response = try await client.rpc(name).execute()
        let status = try JSONDecoder().decode(Status.self, from: response.data)
        guard status.ok else { throw TaneError.rejected(code: status.code ?? "unknown") }
        return response.data
    }
}
