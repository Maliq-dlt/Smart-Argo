import SwiftUI
import TaneCore

/// Full 4-step ESP32 SoftAP Setup & Live ADC / pH Calibration Sheet (`http://192.168.4.1`).
/// 1:1 parity with Android `DeviceSetup.kt`:
/// - Step 1: Connect to `SmartAgro-xxxx` AP + 1s live `moisture_mv` polling + stability check (<= 15 mV) + dry calibration.
/// - Step 2: Wet soil calibration with live `moisture_mv` stability + friendly 422 decoding (`adc_out_of_range`, `invalid_span`).
/// - Step 3: Home Wi-Fi SSID/password (`POST /save`) + optional expandable pH 4.01 / 6.86 calibration (`ph_mv`, `ph4`, `ph686`).
/// - Step 4: Completion & reconnect to regular Wi-Fi.
public struct DeviceSetupSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss

    @State private var step = 1
    @State private var reading: SoftAPCalibrationReading?
    @State private var moistureSamples: [Int] = []
    @State private var phSamples: [Int] = []
    @State private var showPHCalibration = false
    @State private var ssid = ""
    @State private var wifiPass = ""
    @State private var busy = false
    @State private var errorMessage: String?
    @State private var statusNote: String?

    public init() {}

    private var moistureStable: Bool { SoftAPRules.isVoltageStable(moistureSamples) }
    private var phStable: Bool { SoftAPRules.isVoltageStable(phSamples) }

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // 4-step progress indicator.
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Langkah \(step) dari 4")
                            .font(TaneType.caption.weight(.semibold))
                            .foregroundStyle(palette.tint)
                        HStack(spacing: 6) {
                            ForEach(1...4, id: \.self) { idx in
                                Capsule()
                                    .fill(idx <= step ? palette.tint : palette.fill)
                                    .frame(height: 5)
                            }
                        }
                    }

                    if let errorMessage {
                        TaneCard(padding: 14) {
                            Text(errorMessage).font(TaneType.footnote).foregroundStyle(palette.warn)
                        }
                    }
                    if let statusNote {
                        TaneCard(padding: 14) {
                            Text(statusNote).font(TaneType.footnote).foregroundStyle(palette.tint)
                        }
                    }

                    switch step {
                    case 1:
                        stepOneDry
                    case 2:
                        stepTwoWet
                    case 3:
                        stepThreeWifiAndPH
                    default:
                        stepFourDone
                    }
                }
                .padding(20)
            }
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Siapkan alat ESP32")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Tutup") { dismiss() } }
            }
            .task(id: step) {
                guard step <= 3 else { return }
                while !Task.isCancelled {
                    await pollCalibration()
                    try? await Task.sleep(for: .seconds(1))
                }
            }
        }
    }

    private var stepOneDry: some View {
        VStack(alignment: .leading, spacing: 14) {
            TaneCard {
                Text("1. Sambungkan ke Wi-Fi alat & kalibrasi kering")
                    .font(TaneType.headline).foregroundStyle(palette.ink)
                Text("Buka Pengaturan Wi-Fi iPhone lalu sambungkan ke jaringan SmartAgro-xxxx. Pastikan sensor kelembapan kering dan tidak tertancap di tanah.")
                    .font(TaneType.footnote).foregroundStyle(palette.secondary)
                liveVoltageBadge(label: "Tegangan lembap", mv: reading?.moistureMv, stable: moistureStable)
            }
            TanePrimaryButton(busy ? "Menyimpan…" : "Simpan titik kering", disabled: busy) {
                Task {
                    if await postCalibration(stepName: "dry") {
                        moistureSamples = []
                        step = 2
                    }
                }
            }
            TaneSoftButton("Lewati ke Wi-Fi saja") { step = 3 }
        }
    }

    private var stepTwoWet: some View {
        VStack(alignment: .leading, spacing: 14) {
            TaneCard {
                Text("2. Kalibrasi titik basah")
                    .font(TaneType.headline).foregroundStyle(palette.ink)
                Text("Celupkan bagian sensor ke air bersih (jangan merendam konektor atas), tunggu tegangan stabil, lalu simpan.")
                    .font(TaneType.footnote).foregroundStyle(palette.secondary)
                liveVoltageBadge(label: "Tegangan lembap", mv: reading?.moistureMv, stable: moistureStable)
            }
            TanePrimaryButton(busy ? "Menyimpan…" : "Simpan titik basah", disabled: busy) {
                Task {
                    if await postCalibration(stepName: "wet") {
                        step = 3
                    }
                }
            }
            TaneSoftButton("Kembali ke titik kering") { step = 1 }
        }
    }

    private var stepThreeWifiAndPH: some View {
        VStack(alignment: .leading, spacing: 14) {
            TaneCard {
                Text("3. Sambungkan ke Wi-Fi rumah")
                    .font(TaneType.headline).foregroundStyle(palette.ink)
                TextField("Nama Wi-Fi (SSID 2,4 GHz)", text: $ssid)
                    .autocorrectionDisabled()
                    .padding(12).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                SecureField("Kata sandi Wi-Fi", text: $wifiPass)
                    .padding(12).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                if let formErr = SoftAPRules.wifiFormError(ssid: ssid, password: wifiPass), !ssid.isEmpty {
                    Text(formErr).font(TaneType.caption).foregroundStyle(palette.warn)
                }
            }

            // Optional expandable native pH 4.01 & 6.86 calibration section (preserves 4-step flow!).
            TaneCard {
                DisclosureGroup("Kalibrasi sensor pH (opsional)", isExpanded: $showPHCalibration) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Celupkan sensor pH ke cairan acuan pH 4,01 lalu pH 6,86 sampai tegangan stabil.")
                            .font(TaneType.caption).foregroundStyle(palette.secondary)
                        liveVoltageBadge(label: "Tegangan pH", mv: reading?.phMv, stable: phStable)
                        HStack(spacing: 8) {
                            TaneSoftButton("Simpan pH 4,01") {
                                Task { _ = await postCalibration(stepName: "ph4") }
                            }
                            TaneSoftButton("Simpan pH 6,86") {
                                Task { _ = await postCalibration(stepName: "ph686") }
                            }
                        }
                    }
                    .padding(.top, 8)
                }
                .font(TaneType.subhead.weight(.semibold))
                .foregroundStyle(palette.ink)
            }

            TanePrimaryButton(busy ? "Mengirim ke alat…" : "Simpan Wi-Fi & selesai", disabled: SoftAPRules.wifiFormError(ssid: ssid, password: wifiPass) != nil || busy) {
                Task {
                    if await postWifi() { step = 4 }
                }
            }
        }
    }

    private var stepFourDone: some View {
        VStack(spacing: 18) {
            NagiView(face: .happy, interactive: false, draggable: false).frame(width: 96)
            Text("Alat siap mengirim data")
                .font(TaneType.title2).foregroundStyle(palette.ink)
            Text("Sambungkan kembali iPhone ke Wi-Fi normal atau jaringan seluler. Bacaan pertama akan muncul dalam beberapa menit.")
                .font(TaneType.subhead).foregroundStyle(palette.secondary).multilineTextAlignment(.center)
            TanePrimaryButton("Selesai") { dismiss() }
        }
        .padding(.top, 12)
    }

    private func liveVoltageBadge(label: String, mv: Int?, stable: Bool) -> some View {
        HStack {
            Text("\(label): \(mv.map { "\($0) mV" } ?? "Menunggu alat…")")
                .font(TaneType.mono)
                .foregroundStyle(palette.ink)
            Spacer()
            Text(mv == nil ? "Belum terhubung" : (stable ? "Stabil" : "Menstabilkan…"))
                .font(TaneType.caption.weight(.semibold))
                .foregroundStyle(stable ? palette.tint : palette.secondary)
                .padding(.horizontal, 9).padding(.vertical, 4)
                .background((stable ? palette.soft : palette.fill), in: Capsule())
        }
        .padding(10)
        .background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func pollCalibration() async {
        guard let url = URL(string: "http://192.168.4.1/api/calibration") else { return }
        var req = URLRequest(url: url)
        req.timeoutInterval = 3
        req.setValue("1", forHTTPHeaderField: "X-Smart-Agro-Setup")
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, http.statusCode == 200,
              let parsed = SoftAPCalibrationReading.parse(data)
        else { return }
        reading = parsed
        moistureSamples = SoftAPRules.calibrationWindow(moistureSamples, latest: parsed.moistureMv)
        phSamples = SoftAPRules.calibrationWindow(phSamples, latest: parsed.phMv)
    }

    private func postCalibration(stepName: String) async -> Bool {
        guard let url = URL(string: "http://192.168.4.1/api/calibration") else { return false }
        busy = true
        errorMessage = nil
        statusNote = nil
        defer { busy = false }

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 8
        req.setValue("application/x-www-form-urlencoded; charset=UTF-8", forHTTPHeaderField: "Content-Type")
        req.setValue("1", forHTTPHeaderField: "X-Smart-Agro-Setup")
        req.httpBody = Data("point=\(stepName)".utf8)

        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse else { errorMessage = "Respons alat tidak valid."; return false }
            guard http.statusCode == 200 else {
                errorMessage = SoftAPRules.friendlySetupError(statusCode: http.statusCode, responseData: data)
                TaneHaptics.error()
                return false
            }
            guard let reply = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  reply["ok"] as? Bool == true, let saved = reply["saved"] as? Bool,
                  saved || ["dry", "ph4"].contains(stepName) else {
                errorMessage = "Alat belum mengonfirmasi pasangan titik kalibrasi."
                return false
            }
            statusNote = saved ? "Kalibrasi tersimpan di alat." : "Titik pertama diterima. Lanjutkan ke titik kedua."
            TaneHaptics.success()
            return true
        } catch {
            errorMessage = "Tidak dapat menjangkau http://192.168.4.1. Pastikan iPhone tersambung ke Wi-Fi SmartAgro-xxxx."
            TaneHaptics.error()
            return false
        }
    }

    private func postWifi() async -> Bool {
        guard let url = URL(string: "http://192.168.4.1/save") else { return false }
        busy = true
        errorMessage = nil
        defer { busy = false }

        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&+=?")
        let encSSID = ssid.addingPercentEncoding(withAllowedCharacters: allowed) ?? ssid
        let encPass = wifiPass.addingPercentEncoding(withAllowedCharacters: allowed) ?? wifiPass

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 8
        req.setValue("application/x-www-form-urlencoded; charset=UTF-8", forHTTPHeaderField: "Content-Type")
        req.httpBody = Data("ssid=\(encSSID)&pass=\(encPass)".utf8)

        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, http.statusCode == 200,
                  String(data: data, encoding: .utf8)?.contains("Tersimpan") == true
            else {
                errorMessage = "Wi-Fi belum dikonfirmasi tersimpan oleh perangkat."
                TaneHaptics.error()
                return false
            }
            TaneHaptics.success()
            return true
        } catch {
            errorMessage = "Gagal mengirim Wi-Fi ke http://192.168.4.1."
            TaneHaptics.error()
            return false
        }
    }
}
