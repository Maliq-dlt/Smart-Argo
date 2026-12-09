import PhotosUI
import SwiftUI
import TaneCore
import UIKit

/// Full owner Profile screen: square-cropped avatar upload/removal, display name, and Account Deletion flow.
public struct ProfileView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    @State private var nameDraft = ""
    @State private var selectedPhoto: PhotosPickerItem?
    @State private var showDeleteScreen = false

    public init(model: TaneAppModel) { self.model = model }

    private var initials: String {
        let source = model.displayName.isEmpty ? model.emailLabel : model.displayName
        let parts = source.split { $0 == " " || $0 == "." || $0 == "_" || $0 == "-" }.prefix(2)
        return parts.compactMap(\.first).map(String.init).joined().uppercased()
    }

    public var body: some View {
        IslandAwareScrollScaffold(title: "Profil", subtitle: model.emailLabel) {
            TaneCard {
                HStack(spacing: 16) {
                    avatarCircle
                    VStack(alignment: .leading, spacing: 6) {
                        PhotosPicker(selection: $selectedPhoto, matching: .images) { [hasAvatar = model.avatarData != nil, tint = palette.tint] in
                            Text(hasAvatar ? "Ganti foto profil" : "Pilih foto profil")
                                .font(TaneType.subhead.weight(.semibold))
                                .foregroundStyle(tint)
                        }
                        if model.avatarData != nil {
                            Button("Hapus foto") {
                                Task { await model.clearAvatar() }
                            }
                            .font(TaneType.caption)
                            .foregroundStyle(palette.warn)
                        }
                    }
                    Spacer()
                }
            }

            TaneSectionTitle("Nama tampilan")
            TaneCard {
                TextField("Nama panggilan (1–40 karakter)", text: $nameDraft)
                    .padding(12)
                    .background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                TanePrimaryButton("Simpan nama", disabled: nameDraft.trimmingCharacters(in: .whitespaces).isEmpty || model.busy) {
                    Task { await model.updateDisplayName(nameDraft) }
                }
            }

            if !model.isDemo {
                TaneSectionTitle("Penghapusan akun")
                TaneCard {
                    Text("Menghapus akun akan menjadwalkan penghapusan data pribadi dengan masa tenggang agar bisa dibatalkan jika berubah pikiran.")
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.secondary)
                    Button("Jadwalkan hapus akun") {
                        showDeleteScreen = true
                    }
                    .font(TaneType.subhead.weight(.semibold))
                    .foregroundStyle(palette.warn)
                }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { nameDraft = model.displayName }
        .onChange(of: selectedPhoto) { item in
            guard let item else { return }
            Task {
                if let raw = try? await item.loadTransferable(type: Data.self),
                   let jpeg = Self.prepareSquareAvatarJPEG(raw) {
                    await model.uploadAvatar(jpeg)
                }
            }
        }
        .sheet(isPresented: $showDeleteScreen) {
            DeleteAccountSheet(model: model)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
    }

    @ViewBuilder
    private var avatarCircle: some View {
        if let data = model.avatarData, let uiImage = UIImage(data: data) {
            Image(uiImage: uiImage)
                .resizable()
                .scaledToFill()
                .frame(width: 68, height: 68)
                .clipShape(Circle())
        } else {
            Circle()
                .fill(palette.soft)
                .frame(width: 68, height: 68)
                .overlay {
                    Text(initials.isEmpty ? "T" : initials)
                        .font(TaneType.title2)
                        .foregroundStyle(palette.onSoft)
                }
        }
    }

    private static func prepareSquareAvatarJPEG(_ data: Data) -> Data? {
        guard let image = UIImage(data: data) else { return nil }
        let side = min(image.size.width, image.size.height)
        let origin = CGPoint(x: (image.size.width - side) / 2, y: (image.size.height - side) / 2)
        let targetSize = CGSize(width: 320, height: 320)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let rendered = renderer.image { _ in
            let scale = 320.0 / max(side, 1)
            image.draw(in: CGRect(x: -origin.x * scale, y: -origin.y * scale, width: image.size.width * scale, height: image.size.height * scale))
        }
        return rendered.jpegData(compressionQuality: 0.78)
    }
}

private struct DeleteAccountSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel

    @State private var password = ""
    @State private var code = ""
    @State private var confirmed = false
    @State private var showChallenge = false

    private func submit(_ token: String?) {
        Task {
            let ok = await model.requestAccountDeletion(password: password, totpCode: model.accountSecurity?.mfaEnabled == true ? code : nil, captchaToken: token)
            if ok { dismiss() }
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Konfirmasi identitas") {
                    Text("Penghapusan akun menonaktifkan akses dan menjadwalkan pembersihan permanen setelah masa tenggang.")
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.secondary)
                    if model.accountSecurity?.mfaEnabled == true {
                        TextField("Kode autentikator 6 angka", text: $code).keyboardType(.numberPad).textContentType(.oneTimeCode)
                    } else { SecureField("Kata sandi akun saat ini", text: $password) }
                    if let error = model.errorMessage { Text(error) }
                    Toggle("Saya memahami konsekuensi penghapusan akun", isOn: $confirmed)
                }
                Section {
                    Button("Jadwalkan penghapusan akun", role: .destructive) {
                        if model.accountSecurity?.mfaEnabled == false && model.turnstileSiteKey != nil { showChallenge = true }
                        else { submit(nil) }
                    }
                    .disabled(!confirmed || model.accountSecurity == nil || (model.accountSecurity?.mfaEnabled == true ? code.count != 6 : password.isEmpty) || model.busy)
                }
            }
            .task { await model.loadSecurityWorkspace() }
            .sheet(isPresented: $showChallenge) {
                if let key = model.turnstileSiteKey {
                    TurnstileChallengeSheet(siteKey: key, actionName: "login") { submit($0) }
                }
            }
            .navigationTitle("Hapus akun")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Batal") { dismiss() } }
            }
        }
    }
}

/// Shown on launch if the account has a pending scheduled deletion (parity with Android `DeletionPendingScreen`).
public struct DeletionPendingView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel
    let deletion: AccountDeletion

    public init(model: TaneAppModel, deletion: AccountDeletion) {
        self.model = model
        self.deletion = deletion
    }

    public var body: some View {
        VStack(spacing: 20) {
            Spacer()
            NagiView(face: .sad, interactive: false, draggable: false).frame(width: 96)
            Text("Penghapusan akun dijadwalkan")
                .font(TaneType.title1)
                .foregroundStyle(palette.ink)
                .multilineTextAlignment(.center)
            Text("Akun akan dihapus permanen setelah \(deletion.purgeAfter.formatted(date: .long, time: .shortened)). Anda masih dapat membatalkannya sekarang.")
                .font(TaneType.subhead)
                .foregroundStyle(palette.secondary)
                .multilineTextAlignment(.center)

            TanePrimaryButton(model.busy ? "Membatalkan…" : "Batalkan penghapusan", disabled: model.busy) {
                Task { await model.cancelAccountDeletion() }
            }
            .frame(maxWidth: 300)

            Button("Keluar dari akun") {
                Task { await model.signOut() }
            }
            .font(TaneType.subhead)
            .foregroundStyle(palette.warn)

            Spacer()
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(palette.canvas.ignoresSafeArea())
    }
}

/// Full Security & 2FA screen: TOTP enrollment with QR code, Recovery Codes, hold notice, and audit events.
public struct SecurityView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    @State private var totpCode = ""

    public init(model: TaneAppModel) { self.model = model }

    public var body: some View {
        IslandAwareScrollScaffold(title: "Keamanan & 2FA", subtitle: "Autentikator, kode pemulihan & log") {
            if let hold = model.accountSecurity?.holdUntil, hold > Date() {
                TaneCard(padding: 14) {
                    HStack(spacing: 10) {
                        Image(systemName: "lock.shield.fill").foregroundStyle(palette.warn)
                        Text("Masa tahan keamanan aktif hingga \(hold.formatted(date: .abbreviated, time: .shortened)).")
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.ink)
                    }
                }
            }

            // 2FA TOTP Card.
            TaneSectionTitle("Verifikasi 2 langkah (TOTP)")
            TaneCard {
                if model.accountSecurity?.mfaEnabled == true {
                    Label("2FA aktif dan melindungi akun Anda", systemImage: "checkmark.shield.fill")
                        .font(TaneType.headline)
                        .foregroundStyle(palette.tint)
                } else if let enroll = model.totpEnrollment {
                    VStack(spacing: 12) {
                        Text("Pindai QR di aplikasi autentikator (Google Authenticator / 1Password / Apple Passwords):")
                            .font(TaneType.footnote)
                            .foregroundStyle(palette.secondary)
                        QRCodeImageView(content: enroll.uri)
                            .frame(width: 190, height: 190)
                        Button {
                            UIPasteboard.general.string = enroll.secret
                            TaneHaptics.tick()
                        } label: {
                            Label("Salin kunci rahasia", systemImage: "doc.on.doc")
                                .font(TaneType.caption.weight(.semibold))
                                .foregroundStyle(palette.tint)
                        }
                        TextField("Masukkan 6 angka konfirmasi", text: $totpCode)
                            .keyboardType(.numberPad)
                            .textContentType(.oneTimeCode)
                            .padding(12)
                            .background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        TanePrimaryButton("Aktifkan 2FA", disabled: totpCode.count != 6 || model.busy) {
                            Task {
                                await model.confirmTOTPEnrollment(code: totpCode)
                                totpCode = ""
                            }
                        }
                    }
                } else {
                    Text("Aktifkan 2FA TOTP untuk melindungi transfer kepemilikan dan penukaran Sinar.")
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.secondary)
                    TanePrimaryButton("Siapkan autentikator 2FA", systemImage: "shield.lefthalf.filled", disabled: model.isDemo || model.busy) {
                        Task { await model.startTOTPEnrollment() }
                    }
                }
            }

            // Recovery Codes Card.
            TaneSectionTitle("Kode pemulihan")
            TaneCard {
                if let codes = model.generatedRecoveryCodes, !codes.isEmpty {
                    Text("Simpan kode sekali pakai ini di tempat aman. Jangan dibagikan ke siapa pun.")
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.warn)
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                        ForEach(codes, id: \.self) { c in
                            Text(c)
                                .font(TaneType.mono)
                                .foregroundStyle(palette.ink)
                                .padding(8)
                                .frame(maxWidth: .infinity)
                                .background(palette.raised, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                    TaneSoftButton("Salin semua kode", systemImage: "doc.on.doc") {
                        UIPasteboard.general.string = codes.joined(separator: "\n")
                        TaneHaptics.success()
                    }
                } else {
                    if let status = model.recoveryCodeStatus {
                        Text("Tersisa \(status.remaining) dari \(status.total) kode pemulihan aktif.")
                            .font(TaneType.subhead)
                            .foregroundStyle(palette.ink)
                    }
                    TaneSoftButton("Buat kode pemulihan baru", systemImage: "key.fill") {
                        Task { await model.generateRecoveryCodes() }
                    }
                }
            }

            // Security audit log.
            if let events = model.accountSecurity?.events, !events.isEmpty {
                TaneSectionTitle("Riwayat keamanan")
                TaneCard(padding: 14) {
                    ForEach(events) { ev in
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(ev.kind.replacingOccurrences(of: "_", with: " ").capitalized)
                                    .font(TaneType.subhead.weight(.semibold))
                                    .foregroundStyle(palette.ink)
                                if let detail = ev.detail {
                                    Text(detail).font(TaneType.caption).foregroundStyle(palette.secondary)
                                }
                            }
                            Spacer()
                            Text(ev.createdAt.formatted(date: .abbreviated, time: .shortened))
                                .font(TaneType.caption)
                                .foregroundStyle(palette.tertiary)
                        }
                    }
                }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.loadSecurityWorkspace() }
    }
}
