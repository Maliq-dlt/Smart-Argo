import SwiftUI
import TaneCore
import UIKit

/// Full Products, Units Lifecycle, QR Claim, Transfer (with Step-Up Re-Auth), Profile Assign & Ownership Recovery.
/// 1:1 parity with Android `ProductsScreen.kt`.
public struct ProductsManageView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    @State private var tab = 0
    @State private var createUnitFor: Product?
    @State private var renameUnitTarget: PlantUnit?
    @State private var renameDraft = ""
    @State private var assignProfileUnit: PlantUnit?
    @State private var detachDeviceConfirm: OwnedDevice?
    @State private var showQRScanner = false

    // Claim & Lookup state
    @State private var serialInput = ""
    @State private var sealedCode = ""
    @State private var signatureInput = ""
    @State private var publicStatus: ProductPublicStatus?

    // Accept Transfer state
    @State private var acceptSerial = ""
    @State private var acceptCode = ""

    // Ownership Recovery state (5 evidence kinds + >= 20 char statement)
    @State private var recoverySerial = ""
    @State private var recoveryKind = "receipt"
    @State private var recoveryRef = ""
    @State private var recoveryStatement = ""

    public init(model: TaneAppModel) { self.model = model }

    public var body: some View {
        IslandAwareScrollScaffold(
            title: "Produk & Unit",
            subtitle: "Perangkat, profil agronomi, klaim & transfer",
            onRefresh: { await model.loadOwnedUnitsWorkspace() }
        ) {
            Picker("Bagian", selection: $tab) {
                Text("Unit").tag(0)
                Text("Produk & Klaim").tag(1)
            }
            .pickerStyle(.segmented)
            .onChange(of: tab) { _ in TaneHaptics.tick() }

            if let err = model.errorMessage {
                TaneCard(padding: 14) {
                    Text(err).font(TaneType.footnote).foregroundStyle(palette.warn)
                }
            }
            if let note = model.noticeMessage {
                TaneCard(padding: 14) {
                    Text(note).font(TaneType.footnote).foregroundStyle(palette.tint)
                }
            }

            if tab == 0 {
                unitsTab
            } else {
                productsAndClaimTab
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await model.loadOwnedUnitsWorkspace()
        }
        .sheet(item: $createUnitFor) { product in
            CreateUnitSheet(model: model, product: product)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(item: $assignProfileUnit) { unit in
            ProfileAssignSheet(model: model, unit: unit)
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showQRScanner) {
            QRScannerSheet { raw in
                if let parsed = try? ProductScan.parse(raw) {
                    serialInput = parsed.serial
                    Task { publicStatus = await model.lookupProductPublicStatus(serial: parsed.serial) }
                } else {
                    serialInput = raw
                }
            }
        }
        .sheet(isPresented: Binding(
            get: { model.transferReauthProductID != nil },
            set: { if !$0 { model.transferReauthProductID = nil } }
        )) {
            if let pid = model.transferReauthProductID {
                TransferReauthSheet(model: model, productID: pid)
                    .presentationDetents([.medium])
                    .presentationDragIndicator(.visible)
            }
        }
        .alert("Ubah nama unit", isPresented: Binding(get: { renameUnitTarget != nil }, set: { if !$0 { renameUnitTarget = nil } })) {
            TextField("Nama pot", text: $renameDraft)
            Button("Batal", role: .cancel) {}
            Button("Simpan") {
                if let u = renameUnitTarget {
                    Task { await model.renameUnit(unitID: u.id, label: renameDraft) }
                }
            }
        }
        .confirmationDialog(
            "Lepas perangkat dari unit ini?",
            isPresented: Binding(get: { detachDeviceConfirm != nil }, set: { if !$0 { detachDeviceConfirm = nil } }),
            titleVisibility: .visible
        ) {
            Button("Lepas perangkat", role: .destructive) {
                if let dev = detachDeviceConfirm {
                    Task { await model.placeDevice(deviceID: dev.id, unitID: nil) }
                }
            }
            Button("Batal", role: .cancel) {}
        } message: {
            Text("Unit pot tetap aktif dan tidak diarsipkan. Anda dapat memasang kembali perangkat kapan saja.")
        }
    }

    @ViewBuilder
    private var unitsTab: some View {
        let workspace = model.ownedUnitsWorkspace
        let activeUnits = workspace?.active ?? model.snapshot.units
        let archivedUnits = workspace?.archived ?? []
        let devices = workspace?.devices ?? []

        // Create sensor unit section for bare single_pot or garden < 32 active units.
        let eligibleProducts = model.snapshot.products.filter { product in
            let count = activeUnits.filter { $0.productID == product.id }.count
            return (product.variant == "single_pot" && count == 0) || (product.variant == "garden" && count < 32)
        }
        if !eligibleProducts.isEmpty {
            TaneSectionTitle("Tambah unit sensor")
            ForEach(eligibleProducts) { product in
                TaneCard(padding: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(product.serial).font(TaneType.headline).foregroundStyle(palette.ink)
                            Text(product.label).font(TaneType.caption).foregroundStyle(palette.secondary)
                        }
                        Spacer()
                        Button("Buat unit") { createUnitFor = product }
                            .font(TaneType.caption.weight(.semibold))
                            .foregroundStyle(palette.onTint)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(palette.tint, in: Capsule())
                    }
                }
            }
        }

        TaneSectionTitle("Unit aktif (\(activeUnits.count))")
        if activeUnits.isEmpty {
            TaneCard {
                Text("Belum ada unit aktif.")
                    .font(TaneType.subhead)
                    .foregroundStyle(palette.secondary)
            }
        } else {
            ForEach(activeUnits) { unit in
                let placedDevice = devices.first { $0.unitID == unit.id }
                let freeDevices = devices.filter { $0.productID == unit.productID && $0.unitID == nil && $0.status == "active" }

                TaneCard(padding: 15) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(unit.name).font(TaneType.headline).foregroundStyle(palette.ink)
                            Text("\(unit.crop) · \(unit.unitCode(among: activeUnits))")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.secondary)
                        }
                        Spacer()
                        Menu {
                            Button {
                                renameDraft = unit.name
                                renameUnitTarget = unit
                            } label: {
                                Label("Ubah nama", systemImage: "pencil")
                            }
                            Button {
                                assignProfileUnit = unit
                            } label: {
                                Label("Profil agronomi", systemImage: "doc.text.magnifyingglass")
                            }
                            if let dev = placedDevice {
                                Button {
                                    detachDeviceConfirm = dev
                                } label: {
                                    Label("Lepas perangkat dari unit ini", systemImage: "link.badge.minus")
                                }
                            } else if let free = freeDevices.first {
                                Button {
                                    Task { await model.placeDevice(deviceID: free.id, unitID: unit.id) }
                                } label: {
                                    Label("Pasang perangkat", systemImage: "link.badge.plus")
                                }
                            }
                            Divider()
                            Button(role: .destructive) {
                                Task { await model.archiveUnit(unitID: unit.id) }
                            } label: {
                                Label("Arsipkan unit", systemImage: "archivebox")
                            }
                        } label: {
                            Image(systemName: "ellipsis.circle.fill")
                                .font(.system(size: 22))
                                .foregroundStyle(palette.tint)
                        }
                    }

                    HStack(spacing: 8) {
                        Label(placedDevice == nil ? "Tanpa perangkat terpasang" : "Perangkat terpasang",
                              systemImage: placedDevice == nil ? "sensor.tag.radiowaves.forward" : "checkmark.circle.fill")
                            .font(TaneType.caption)
                            .foregroundStyle(placedDevice == nil ? palette.secondary : palette.tint)
                    }
                }
            }
        }

        if !archivedUnits.isEmpty {
            TaneSectionTitle("Unit diarsipkan (\(archivedUnits.count))")
            ForEach(archivedUnits) { unit in
                TaneCard(padding: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(unit.name).font(TaneType.subhead.weight(.semibold)).foregroundStyle(palette.ink)
                            Text(unit.crop).font(TaneType.caption).foregroundStyle(palette.secondary)
                        }
                        Spacer()
                        Button("Pulihkan") {
                            Task { await model.restoreUnit(unitID: unit.id) }
                        }
                        .font(TaneType.caption.weight(.semibold))
                        .foregroundStyle(palette.tint)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var productsAndClaimTab: some View {
        // Owned Products & Transfer Offers
        if !model.snapshot.products.isEmpty {
            TaneSectionTitle("Produk milik saya")
            ForEach(model.snapshot.products) { product in
                TaneCard(padding: 15) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(product.serial).font(TaneType.headline).foregroundStyle(palette.ink)
                            Text(product.label).font(TaneType.caption).foregroundStyle(palette.secondary)
                        }
                        Spacer()
                        Button("Transfer") {
                            Task { await model.startProductTransfer(productID: product.id) }
                        }
                        .font(TaneType.caption.weight(.semibold))
                        .foregroundStyle(palette.onSoft)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(palette.soft, in: Capsule())
                    }

                    if let offer = model.activeTransferOffer, model.activeTransferProductID == product.id {
                        Divider().overlay(palette.separator)
                        VStack(spacing: 10) {
                            Text("Kode transfer aktif (berlaku hingga \(offer.expiresAt.formatted(date: .omitted, time: .shortened)))")
                                .font(TaneType.caption).foregroundStyle(palette.warn)
                            QRCodeImageView(content: offer.code).frame(width: 150, height: 150)
                            Text(offer.code).font(TaneType.mono).foregroundStyle(palette.ink).multilineTextAlignment(.center)
                            HStack {
                                Button("Salin kode") {
                                    UIPasteboard.general.string = offer.code
                                    TaneHaptics.tick()
                                }
                                .font(TaneType.caption.weight(.semibold)).foregroundStyle(palette.tint)
                                Spacer()
                                Button("Batalkan transfer", role: .destructive) {
                                    Task { await model.cancelProductTransfer(productID: product.id) }
                                }
                                .font(TaneType.caption.weight(.semibold))
                            }
                        }
                    }
                }
            }
        }

        // QR Scan, Serial Lookup & Product Claim
        TaneSectionTitle("Klaim produk baru")
        TaneCard {
            HStack {
                TextField("Nomor seri (mis. SA-POT-0001)", text: $serialInput)
                    .textInputAutocapitalization(.characters).autocorrectionDisabled()
                    .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                Button {
                    showQRScanner = true
                } label: {
                    Image(systemName: "qrcode.viewfinder")
                        .font(.system(size: 22))
                        .foregroundStyle(palette.onTint)
                        .frame(width: 44, height: 44)
                        .background(palette.tint, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }

            TaneSoftButton("Periksa status nomor seri") {
                Task { publicStatus = await model.lookupProductPublicStatus(serial: serialInput) }
            }

            if let status = publicStatus {
                Text("Seri \(status.serial) · \(status.variant) · \(status.claimed ? "Sudah diklaim" : "Siap diklaim")")
                    .font(TaneType.footnote)
                    .foregroundStyle(status.claimed ? palette.secondary : palette.tint)
            }

            if let challenge = model.activationChallenge {
                Text("Nonce siap: \(challenge.challenge.prefix(24))…")
                    .font(TaneType.mono).foregroundStyle(palette.secondary)
                TextField("Kode tersegel produk", text: $sealedCode)
                    .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                TextField("Tanda tangan Ed25519 (base64)", text: $signatureInput)
                    .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                TanePrimaryButton("Klaim kepemilikan", disabled: sealedCode.isEmpty || signatureInput.isEmpty || model.busy) {
                    Task {
                        await model.claimProduct(nonceID: challenge.nonceID, sealedCode: sealedCode, signature: signatureInput)
                    }
                }
            } else {
                TanePrimaryButton("Minta challenge aktivasi", disabled: serialInput.trimmingCharacters(in: .whitespaces).isEmpty || model.busy) {
                    Task { await model.requestActivationChallenge(serial: serialInput) }
                }
            }
        }

        // Accept Transfer
        TaneSectionTitle("Terima transfer kepemilikan")
        TaneCard {
            TextField("Nomor seri produk", text: $acceptSerial)
                .textInputAutocapitalization(.characters).autocorrectionDisabled()
                .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            TextField("Kode transfer 32 karakter heksadesimal", text: $acceptCode)
                .textInputAutocapitalization(.characters).autocorrectionDisabled()
                .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            TaneSoftButton("Terima kepemilikan") {
                Task { await model.acceptProductTransfer(serial: acceptSerial, code: acceptCode) }
            }
        }

        // Ownership Recovery Form (5 evidence kinds + >= 20 char statement)
        TaneSectionTitle("Ajukan pemulihan kepemilikan")
        TaneCard {
            TextField("Nomor seri produk", text: $recoverySerial)
                .textInputAutocapitalization(.characters).autocorrectionDisabled()
                .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(RecoveryEvidence.allowedKinds, id: \.id) { kind in
                        Button(kind.label) {
                            TaneHaptics.tick()
                            recoveryKind = kind.id
                        }
                        .font(TaneType.caption.weight(.semibold))
                        .foregroundStyle(recoveryKind == kind.id ? palette.onTint : palette.ink)
                        .padding(.horizontal, 11).padding(.vertical, 7)
                        .background(recoveryKind == kind.id ? palette.tint : palette.soft, in: Capsule())
                    }
                }
            }

            TextField("Referensi bukti (nomor nota / keterangan foto)", text: $recoveryRef)
                .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))

            TextField("Kronologi kepemilikan (minimal 20 karakter)", text: $recoveryStatement, axis: .vertical)
                .lineLimit(3...6)
                .padding(11).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))

            let remaining = max(0, 20 - recoveryStatement.trimmingCharacters(in: .whitespacesAndNewlines).count)
            if remaining > 0 {
                Text("Butuh \(remaining) karakter lagi.")
                    .font(TaneType.caption).foregroundStyle(palette.secondary)
            }

            TanePrimaryButton(
                "Kirim permohonan pemulihan",
                disabled: recoverySerial.isEmpty || recoveryRef.isEmpty || remaining > 0 || model.busy
            ) {
                Task {
                    let ev = RecoveryEvidence(kind: recoveryKind, reference: recoveryRef)
                    let ok = await model.submitOwnershipRecovery(serial: recoverySerial, statement: recoveryStatement, evidence: [ev])
                    if ok {
                        recoverySerial = ""; recoveryRef = ""; recoveryStatement = ""
                    }
                }
            }
        }
    }
}

/// Step-Up Re-Authentication Sheet triggered automatically when transfer returns `reauth_required`.
private struct TransferReauthSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let productID: String

    @State private var password = ""
    @State private var totpCode = ""

    @State private var showChallenge = false
    private var needsTOTP: Bool { model.accountSecurity?.mfaEnabled == true }

    private func submit(_ token: String?) {
        Task {
            _ = await model.reverifyAndCreateTransfer(productID: productID, password: needsTOTP ? nil : password,
                                                      totpCode: needsTOTP ? totpCode : nil, captchaToken: token)
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                NagiView(face: .hidden, interactive: false, draggable: false).frame(width: 82)
                Text("Konfirmasi ulang identitas sebelum membuat kode transfer kepemilikan.")
                    .font(TaneType.subhead).foregroundStyle(palette.secondary).multilineTextAlignment(.center)

                if needsTOTP {
                    TextField("Kode autentikator 6 angka", text: $totpCode)
                        .keyboardType(.numberPad).textContentType(.oneTimeCode)
                        .padding(14).background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                } else {
                    SecureField("Kata sandi akun", text: $password)
                        .textContentType(.password)
                        .padding(14).background(palette.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }

                if let error = model.errorMessage { Text(error).foregroundStyle(palette.warn) }
                TanePrimaryButton("Verifikasi & buat transfer", disabled: (needsTOTP ? totpCode.count != 6 : password.isEmpty) || model.busy) {
                    if !needsTOTP && model.turnstileSiteKey != nil { showChallenge = true }
                    else { submit(nil) }
                }
                Spacer()
            }
            .padding(20)
            .background(palette.canvas.ignoresSafeArea())
            .sheet(isPresented: $showChallenge) {
                if let key = model.turnstileSiteKey {
                    TurnstileChallengeSheet(siteKey: key, actionName: "login") { submit($0) }
                }
            }
            .navigationTitle("Verifikasi transfer")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Batal") { model.transferReauthProductID = nil; dismiss() }
                }
            }
        }
    }
}

/// Inspects full published agronomy profile provenance and allows assigning a published profile version to a unit.
public struct ProfileAssignSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var model: TaneAppModel
    let unit: PlantUnit

    @State private var selectedProfileID: String = ""
    @State private var details: PublishedProfileDetails?
    @State private var loading = false

    public init(model: TaneAppModel, unit: PlantUnit) {
        self.model = model
        self.unit = unit
    }

    public var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    TaneCard {
                        Text(unit.name).font(TaneType.title3).foregroundStyle(palette.ink)
                        Text("Profil aktif: \(unit.crop)").font(TaneType.footnote).foregroundStyle(palette.secondary)
                    }

                    if !model.availableProfiles.isEmpty {
                        TaneSectionTitle("Pilih profil terkurasi")
                        TaneCard {
                            Picker("Profil", selection: $selectedProfileID) {
                                ForEach(model.availableProfiles) { p in
                                    Text("\(p.species) · v\(p.version) (\(p.evidence))").tag(p.id)
                                }
                            }
                            .pickerStyle(.menu)
                            .onChange(of: selectedProfileID) { newID in
                                Task {
                                    loading = true
                                    details = await model.loadPublishedProfileDetails(versionID: newID)
                                    loading = false
                                }
                            }
                        }
                    }

                    if loading {
                        ProgressView("Memuat detail sumber agronomi…")
                    } else if let d = details {
                        TaneCard {
                            Text("\(d.species) · v\(d.version)").font(TaneType.headline).foregroundStyle(palette.ink)
                            Text("Lingkup: \(d.contextScope)").font(TaneType.footnote).foregroundStyle(palette.secondary)
                            if let lo = d.moistureLow, let hi = d.moistureHigh {
                                Text("Pita lembap acuan: \(Int(lo))–\(Int(hi))%").font(TaneType.subhead).foregroundStyle(palette.tint)
                            }
                            Text("Sumber & lisensi: \(d.sourceMethodLicense)").font(TaneType.caption).foregroundStyle(palette.tertiary)
                        }
                    }

                    TanePrimaryButton("Terapkan profil ke unit ini", disabled: selectedProfileID.isEmpty || model.busy) {
                        Task {
                            let ok = await model.assignUnitProfile(unitID: unit.id, profileVersionID: selectedProfileID)
                            if ok { dismiss() }
                        }
                    }
                }
                .padding(20)
            }
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Profil agronomi")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Tutup") { dismiss() } }
            }
            .task {
                await model.loadPublishedProfiles()
                selectedProfileID = unit.profileVersionID ?? model.availableProfiles.first?.id ?? ""
                if !selectedProfileID.isEmpty {
                    details = await model.loadPublishedProfileDetails(versionID: selectedProfileID)
                }
            }
        }
    }
}
