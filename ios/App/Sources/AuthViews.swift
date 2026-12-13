import SwiftUI
import TaneCore

/// Full-bleed Welcome screen: WelcomeGardenView extends smoothly behind Dynamic Island with zero Frame-0 blink.
public struct WelcomeScreen: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.taneStill) private var reduceMotion
    @ObservedObject var model: TaneAppModel

    @StateObject private var beat = WelcomeBeatModel()
    @State private var showSignIn = false
    @State private var showSignUp = false

    public init(model: TaneAppModel) {
        self.model = model
    }

    public var body: some View {
        GeometryReader { geo in
            let metrics = IslandMetrics(insets: geo.safeAreaInsets)
            ZStack {
                WelcomeGardenView { normX in
                    if !reduceMotion { beat.lookTowardTap(normalizedX: normX) }
                }

                ScrollView(showsIndicators: false) {
                    VStack(spacing: 0) {
                        Spacer().frame(height: metrics.chromeTopInset + 18)

                        VStack(spacing: 8) {
                            Text("Tane")
                                .font(TaneType.largeTitle)
                                .foregroundStyle(palette.ink)
                            Text("Rawat kebun dengan tenang,\ndibantu Nagi dan Ritsu.")
                                .font(TaneType.callout)
                                .foregroundStyle(palette.secondary)
                                .multilineTextAlignment(.center)
                        }
                        .padding(.horizontal, 28)

                        Spacer(minLength: 24)

                        // Interactive mascots + blooming WaterSprout resting on the hills (1:1 Android WelcomeBeat).
                        HStack(alignment: .bottom, spacing: 14) {
                            NagiView(face: beat.nagiFace, lookX: beat.nagiLook, interactive: true)
                                .frame(width: 110)
                            RitsuView(face: beat.ritsuFace, lookX: beat.ritsuLook, interactive: true, onTap: {
                                if !reduceMotion { beat.requestWatering() }
                            })
                            .frame(width: 78)
                            WelcomeWaterSproutView(beat: beat)
                                .padding(.bottom, 4)
                        }
                        .padding(.bottom, 22)

                        // Action deck in comfortable one-handed thumb zone (HIG designing-for-ios.md).
                        VStack(spacing: 11) {
                            if let notice = model.noticeMessage {
                                Text(notice).font(TaneType.footnote).foregroundStyle(palette.ink)
                            }
                            TanePrimaryButton("Masuk", systemImage: "person.fill") {
                                showSignIn = true
                            }
                            TaneSoftButton("Daftar akun baru") {
                                showSignUp = true
                            }
                            Button {
                                TaneHaptics.press()
                                model.enterDemoMode()
                            } label: {
                                Text("Coba tanpa akun")
                                    .font(TaneType.subhead.weight(.medium))
                                    .foregroundStyle(palette.tint)
                                    .frame(maxWidth: .infinity)
                                    .frame(minHeight: 44)
                            }
                            .buttonStyle(FluidPressButtonStyle())
                        }
                        .padding(.horizontal, 22)
                        .padding(.top, 18)
                        .padding(.bottom, 22)
                        .background(
                            RoundedRectangle(cornerRadius: 30, style: .continuous)
                                .fill(.ultraThinMaterial)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 30, style: .continuous)
                                        .fill(palette.cell.opacity(0.68))
                                )
                                .ignoresSafeArea(edges: .bottom)
                        )
                    }
                    .frame(minHeight: geo.size.height)
                }
            }
        }
        .onAppear { beat.stop(reduced: reduceMotion) }
        .onChange(of: reduceMotion) { beat.stop(reduced: $0) }
        .onDisappear { beat.stop(reduced: reduceMotion) }
        .sheet(isPresented: $showSignIn) {
            SignInSheet(model: model)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showSignUp) {
            SignUpSheet(model: model)
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
        }
    }
}

private struct SignInSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel

    @State private var email = ""
    @State private var password = ""
    @State private var revealPassword = false
    @State private var showResetSheet = false
    @State private var showTurnstile = false
    @FocusState private var field: Field?

    private enum Field { case email, password }

    private var nagiFace: MascotFace {
        if field == .password {
            return revealPassword ? .peek : .hidden
        }
        if field == .email { return .focus }
        return .neutral
    }

    private var emailLookX: CGFloat {
        guard field == .email else { return 0 }
        return min(1, max(-1, CGFloat(email.count) / 14.0 - 0.6))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 18) {
                    NagiView(face: nagiFace, lookX: emailLookX, interactive: false, draggable: false)
                        .frame(width: 92)
                        .padding(.top, 4)

                    if !model.backendConfigured {
                        Text("Mode lokal: `TANE_SUPABASE_URL` belum diisi di Info.plist/xcconfig. Tutup sheet ini lalu pilih \"Coba tanpa akun\" untuk mencoba seluruh UI.")
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.dryInk)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(palette.soft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }

                    if let err = model.errorMessage {
                        Text(err)
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.warn)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }

                    VStack(spacing: 12) {
                        TextField("Email akun", text: $email)
                            .textContentType(.emailAddress)
                            .keyboardType(.emailAddress)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .focused($field, equals: .email)
                            .padding(14)
                            .background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        HStack {
                            Group {
                                if revealPassword {
                                    TextField("Kata sandi", text: $password)
                                } else {
                                    SecureField("Kata sandi", text: $password)
                                }
                            }
                            .textContentType(.password)
                            .focused($field, equals: .password)

                            Button {
                                TaneHaptics.tick()
                                revealPassword.toggle()
                            } label: {
                                Image(systemName: revealPassword ? "eye.slash" : "eye")
                                    .foregroundStyle(palette.secondary)
                                    .frame(width: 32, height: 32)
                            }
                            .accessibilityLabel(revealPassword ? "Sembunyikan sandi" : "Tampilkan sandi")
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }

                    TanePrimaryButton(model.busy ? "Memeriksa…" : "Masuk", disabled: model.busy || email.isEmpty || password.isEmpty) {
                        if let key = model.turnstileSiteKey, !key.isEmpty {
                            showTurnstile = true
                        } else {
                            Task {
                                await model.signIn(email: email, password: password, captchaToken: nil)
                                if model.route != .welcome { dismiss() }
                            }
                        }
                    }

                    Button("Lupa kata sandi?") {
                        TaneHaptics.tick()
                        showResetSheet = true
                    }
                    .font(TaneType.footnote.weight(.medium))
                    .foregroundStyle(palette.tint)
                    .padding(.top, 4)
                }
                .padding(20)
            }
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Masuk")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Tutup") { dismiss() }
                }
            }
            .sheet(isPresented: $showResetSheet) {
                ResetPasswordSheet(model: model, initialEmail: email)
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
            }
            .sheet(isPresented: $showTurnstile) {
                if let key = model.turnstileSiteKey {
                    TurnstileChallengeSheet(siteKey: key, actionName: "login") { token in
                        Task {
                            await model.signIn(email: email, password: password, captchaToken: token)
                            if model.route != .welcome { dismiss() }
                        }
                    }
                    .presentationDetents([.medium])
                }
            }
        }
    }
}

private struct ResetPasswordSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel

    @State private var email: String
    @State private var otpCode = ""
    @State private var newPassword = ""
    @State private var step = 0
    @State private var showChallenge = false

    init(model: TaneAppModel, initialEmail: String) {
        self.model = model
        self._email = State(initialValue: initialEmail)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    NagiView(face: step == 0 ? .focus : .hidden, interactive: false, draggable: false).frame(width: 84)
                    if let err = model.errorMessage {
                        Text(err).font(TaneType.footnote).foregroundStyle(palette.warn).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if step == 0 {
                        Text("Kami akan mengirim kode reset 6 angka ke email akun Anda.")
                            .font(TaneType.subhead).foregroundStyle(palette.secondary)
                        TextField("Email akun", text: $email)
                            .textContentType(.emailAddress).keyboardType(.emailAddress)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .padding(14).background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        TanePrimaryButton(model.busy ? "Mengirim…" : "Kirim kode reset", disabled: email.isEmpty || model.busy) {
                            if model.turnstileSiteKey != nil { showChallenge = true }
                            else { Task { if await model.requestPasswordReset(email: email) { step = 1 } } }
                        }
                    } else {
                        TextField("Kode 6 angka dari email", text: $otpCode)
                            .keyboardType(.numberPad).textContentType(.oneTimeCode)
                            .padding(14).background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        SecureField("Kata sandi baru (minimal 8 karakter)", text: $newPassword)
                            .textContentType(.newPassword)
                            .padding(14).background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        TanePrimaryButton(model.busy ? "Menyimpan…" : "Simpan sandi baru", disabled: otpCode.count != 6 || newPassword.count < 8 || model.busy) {
                            Task {
                                if await model.completePasswordReset(email: email, code: otpCode, newPassword: newPassword) {
                                    dismiss()
                                }
                            }
                        }
                    }
                }
                .padding(20)
            }
            .background(palette.canvas.ignoresSafeArea())
            .sheet(isPresented: $showChallenge) {
                if let key = model.turnstileSiteKey {
                    TurnstileChallengeSheet(siteKey: key, actionName: "reset") { token in
                        Task { if await model.requestPasswordReset(email: email, captchaToken: token) { step = 1 } }
                    }
                }
            }
            .navigationTitle("Reset kata sandi")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Tutup") { dismiss() } }
            }
        }
    }
}

private struct SignUpSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel

    @State private var name = ""
    @State private var email = ""
    @State private var password = ""
    @State private var otpCode = ""
    @State private var awaitingOTP = false
    @State private var showChallenge = false

    private func register(_ token: String?) async {
        if await model.signUp(email: email, password: password, name: name, captchaToken: token) { awaitingOTP = true }
        else if model.route != .welcome { dismiss() }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    NagiView(face: awaitingOTP ? .focus : .happy, interactive: false, draggable: false)
                        .frame(width: 84)

                    if let err = model.errorMessage {
                        Text(err).font(TaneType.footnote).foregroundStyle(palette.warn).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if let note = model.noticeMessage {
                        Text(note).font(TaneType.footnote).foregroundStyle(palette.tint).frame(maxWidth: .infinity, alignment: .leading)
                    }

                    if awaitingOTP {
                        TextField("Kode 6 angka dari email", text: $otpCode)
                            .keyboardType(.numberPad)
                            .textContentType(.oneTimeCode)
                            .padding(14)
                            .background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        TanePrimaryButton(model.busy ? "Memverifikasi…" : "Verifikasi kode", disabled: model.busy || otpCode.count != 6) {
                            Task {
                                await model.verifySignupOTP(email: email, code: otpCode)
                                if model.route != .welcome { dismiss() }
                            }
                        }
                    } else {
                        TextField("Nama panggilan", text: $name)
                            .textContentType(.name)
                            .padding(14)
                            .background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        TextField("Email", text: $email)
                            .textContentType(.emailAddress)
                            .keyboardType(.emailAddress)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .padding(14)
                            .background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        SecureField("Kata sandi (minimal 8 karakter)", text: $password)
                            .textContentType(.newPassword)
                            .padding(14)
                            .background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        TanePrimaryButton(model.busy ? "Mendaftar…" : "Buat akun", disabled: model.busy || email.isEmpty || password.count < 8) {
                            if model.turnstileSiteKey != nil { showChallenge = true }
                            else { Task { await register(nil) } }
                        }
                    }
                }
                .padding(20)
            }
            .background(palette.canvas.ignoresSafeArea())
            .sheet(isPresented: $showChallenge) {
                if let key = model.turnstileSiteKey {
                    TurnstileChallengeSheet(siteKey: key, actionName: "signup") { token in Task { await register(token) } }
                }
            }
            .navigationTitle("Daftar akun")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Tutup") { dismiss() }
                }
            }
        }
    }
}

/// 6-digit TOTP authenticator verification view.
public struct MFAChallengeView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel
    @State private var code = ""

    public init(model: TaneAppModel) {
        self.model = model
    }

    public var body: some View {
        VStack(spacing: 22) {
            Spacer()
            NagiView(face: .hidden, interactive: false, draggable: false)
                .frame(width: 96)
            Text("Verifikasi 2 langkah")
                .font(TaneType.title1)
                .foregroundStyle(palette.ink)
            Text("Masukkan 6 angka dari aplikasi autentikator Anda.")
                .font(TaneType.subhead)
                .foregroundStyle(palette.secondary)
                .multilineTextAlignment(.center)

            if let err = model.errorMessage {
                Text(err).font(TaneType.footnote).foregroundStyle(palette.warn)
            }

            TextField("000000", text: $code)
                .font(TaneType.title2.monospacedDigit())
                .multilineTextAlignment(.center)
                .keyboardType(.numberPad)
                .textContentType(.oneTimeCode)
                .padding(16)
                .background(palette.cell, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .frame(maxWidth: 220)

            TanePrimaryButton(model.busy ? "Memeriksa…" : "Lanjutkan", disabled: model.busy || code.count != 6) {
                Task { await model.verifyTOTP(code: code) }
            }
            .frame(maxWidth: 280)

            Button("Batal dan keluar") {
                Task { await model.signOut() }
            }
            .font(TaneType.subhead)
            .foregroundStyle(palette.secondary)

            Spacer()
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(palette.canvas.ignoresSafeArea())
    }
}
