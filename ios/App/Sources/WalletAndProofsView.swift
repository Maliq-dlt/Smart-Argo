import SwiftUI
import TaneCore

/// Full Dompet Sinar Wallet, Halving Schedule, Reward Catalog (with 2FA step-up), Appeals & Chain Proofs.
/// 1:1 parity with Android `Wallet.kt` + `FeatureScreens.kt` (`RewardsScreen` + `ProofsScreen`).
public struct RewardsWalletView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    @State private var otpItem: RewardItem?
    @State private var otpCode = ""
    @State private var showAppealSheet = false
    @State private var appealText = ""
    @State private var appealSubject = ""
    @State private var appealRequestID = UUID()
    @State private var appealKind = "energy_missing"

    public init(model: TaneAppModel) { self.model = model }

    private var balance: RewardBalance? {
        model.rewardWorkspace?.balance ?? model.snapshot.rewardBalance
    }

    public var body: some View {
        IslandAwareScrollScaffold(
            title: "Dompet Sinar",
            subtitle: model.isDemo ? "Contoh panen energi & token" : "Panen surya, halving & katalog",
            onRefresh: { await model.loadRewardsWorkspace() }
        ) {
            // Balance hero card.
            if let balance {
                TaneCard(padding: 20) {
                    Text("Saldo tersedia").font(TaneType.caption).foregroundStyle(palette.secondary)
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        TaneReading(text: "\(balance.available)")
                            .font(TaneType.figure)
                            .foregroundStyle(palette.ink)
                        Text("Sinar")
                            .font(TaneType.title3)
                            .foregroundStyle(palette.sun)
                    }
                    HStack(spacing: 16) {
                        Text("Terkonfirmasi: \(balance.confirmed)")
                        Text("Dipesan: \(balance.reserved)")
                    }
                    .font(TaneType.caption.monospacedDigit())
                    .foregroundStyle(palette.secondary)

                    if let policy = model.rewardWorkspace?.policySummary {
                        Text(policy)
                            .font(TaneType.caption)
                            .foregroundStyle(palette.tint)
                    }
                }
            }

            // Halving schedule card (`HalvingSteps` parity).
            if let policy = model.snapshot.energySummary?.policy {
                TaneSectionTitle("Tahap halving energi")
                TaneCard {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("Era \(policy.era + 1) · \(String(format: "%.1f", policy.effectiveWh)) Wh / Sinar")
                                .font(TaneType.headline)
                                .foregroundStyle(palette.ink)
                            Text("Sisa terakumulasi: \(String(format: "%.1f", policy.remainderWh)) Wh · Batas \(policy.dailyCap)/hari")
                                .font(TaneType.caption)
                                .foregroundStyle(palette.secondary)
                        }
                        Spacer()
                    }
                    if let next = policy.nextHalvingAt {
                        Text("Halving berikutnya: \(next.formatted(date: .abbreviated, time: .shortened))")
                            .font(TaneType.caption)
                            .foregroundStyle(palette.sun)
                    }
                }
            }

            // 7-day solar vs load chart (`EnergyWeek` parity).
            if let energy = model.snapshot.energySummary, !energy.days.isEmpty {
                TaneSectionTitle("Panen surya 7 hari")
                TaneCard {
                    let maxWh = max(1, energy.days.map { max($0.solarWh, $0.loadWh) }.max() ?? 1)
                    HStack(alignment: .bottom, spacing: 8) {
                        ForEach(energy.days) { day in
                            VStack(spacing: 4) {
                                HStack(alignment: .bottom, spacing: 2) {
                                    Capsule().fill(palette.sun).frame(width: 9, height: max(4, CGFloat(day.solarWh / maxWh) * 58))
                                    Capsule().fill(palette.secondary.opacity(0.4)).frame(width: 9, height: max(4, CGFloat(day.loadWh / maxWh) * 58))
                                }
                                Text(String(day.day.suffix(2))).font(TaneType.caption).foregroundStyle(palette.tertiary)
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                    .frame(height: 80, alignment: .bottom)

                    HStack(spacing: 14) {
                        Label("Panen surya (Wh)", systemImage: "sun.max.fill").foregroundStyle(palette.sun)
                        Label("Beban alat (Wh)", systemImage: "bolt.fill").foregroundStyle(palette.secondary)
                    }
                    .font(TaneType.caption)
                }
            }

            // Reward Catalog.
            if let catalog = model.rewardWorkspace?.catalog, !catalog.isEmpty, let bal = balance {
                TaneSectionTitle("Katalog penukaran")
                ForEach(catalog) { item in
                    TaneCard(padding: 15) {
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(item.title).font(TaneType.headline).foregroundStyle(palette.ink)
                                Text("\(item.cost) Sinar · Stok \(max(0, item.stock - item.reserved))")
                                    .font(TaneType.caption).foregroundStyle(palette.secondary)
                            }
                            Spacer()
                            Button("Tukar") {
                                otpItem = item
                            }
                            .font(TaneType.caption.weight(.semibold))
                            .foregroundStyle(palette.onTint)
                            .padding(.horizontal, 14).padding(.vertical, 7)
                            .background(palette.tint.opacity(item.canReserve(with: bal) ? 1 : 0.35), in: Capsule())
                            .disabled(!item.canReserve(with: bal) || model.busy)
                        }
                    }
                }
            }

            // Redemptions.
            if let redemptions = model.rewardWorkspace?.redemptions, !redemptions.isEmpty {
                TaneSectionTitle("Penukaran saya")
                ForEach(redemptions) { r in
                    TaneCard(padding: 14) {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(r.title).font(TaneType.subhead.weight(.semibold)).foregroundStyle(palette.ink)
                                Text("\(r.points) Sinar · \(r.status)").font(TaneType.caption).foregroundStyle(palette.secondary)
                            }
                            Spacer()
                            if r.status == "reserved" {
                                Button("Batalkan", role: .destructive) {
                                    Task { await model.cancelRedemption(id: r.id) }
                                }
                                .font(TaneType.caption.weight(.semibold))
                            }
                        }
                    }
                }
            }

            // Appeals & Chain Proofs entry.
            TaneCard(padding: 14) {
                NavigationLink {
                    ChainProofsView(model: model)
                } label: {
                    HStack {
                        Label("Bukti integritas & rencana on-chain", systemImage: "checkmark.seal.fill")
                            .font(TaneType.subhead.weight(.semibold))
                            .foregroundStyle(palette.ink)
                        Spacer()
                        Image(systemName: "chevron.right").foregroundStyle(palette.tertiary)
                    }
                }
                .buttonStyle(.plain)

                if !model.isDemo {
                    Divider().overlay(palette.separator)
                    Button {
                        showAppealSheet = true
                    } label: {
                        HStack {
                            Label("Ajukan banding perhitungan Sinar", systemImage: "exclamationmark.bubble")
                                .font(TaneType.subhead.weight(.semibold))
                                .foregroundStyle(palette.tint)
                            Spacer()
                            Image(systemName: "chevron.right").foregroundStyle(palette.tertiary)
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.loadRewardsWorkspace() }
        .sheet(item: $otpItem) { item in
            NavigationStack {
                VStack(spacing: 16) {
                    Text("Tukar \(item.title) (\(item.cost) Sinar)")
                        .font(TaneType.headline).foregroundStyle(palette.ink)
                    Text("Masukkan kode autentikator 6 angka jika akun mengaktifkan 2FA (kosongkan bila belum diperlukan).")
                        .font(TaneType.footnote).foregroundStyle(palette.secondary).multilineTextAlignment(.center)
                    TextField("Kode 2FA (opsional / 6 angka)", text: $otpCode)
                        .keyboardType(.numberPad).textContentType(.oneTimeCode)
                        .padding(12).background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    TanePrimaryButton("Konfirmasi penukaran", disabled: model.busy) {
                        Task {
                            let ok = await model.reserveReward(itemID: item.id, otp: otpCode.isEmpty ? nil : otpCode)
                            otpCode = ""
                            if ok { otpItem = nil }
                        }
                    }
                    Spacer()
                }
                .padding(20)
                .background(palette.canvas.ignoresSafeArea())
                .navigationTitle("Konfirmasi Sinar")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Batal") { otpItem = nil } }
                }
            }
            .presentationDetents([.medium])
        }
        .sheet(isPresented: $showAppealSheet) {
            NavigationStack {
                Form {
                    Picker("Jenis banding", selection: $appealKind) {
                        Text("Energi tidak tercatat").tag("energy_missing")
                        Text("Masalah penukaran").tag("redemption_issue")
                    }
                    if appealKind == "redemption_issue", let rows = model.rewardWorkspace?.redemptions, !rows.isEmpty {
                        Picker("Penukaran", selection: $appealSubject) {
                            Text("Pilih penukaran").tag("")
                            ForEach(rows) { r in
                                Text("\(r.title) · \(r.at.formatted(date: .abbreviated, time: .shortened))").tag(r.id)
                            }
                        }
                    } else {
                        TextField(appealKind == "energy_missing" ? "ID bukti energi" : "ID penukaran", text: $appealSubject)
                            .textInputAutocapitalization(.never)
                    }
                    if let error = model.errorMessage { Text(error) }
                    TextField("Jelaskan kendala (min. 10 karakter)", text: $appealText, axis: .vertical)
                        .lineLimit(3...6)
                }
                .onChange(of: appealKind) { _ in appealSubject = ""; appealRequestID = UUID() }
                .onChange(of: appealSubject) { _ in appealRequestID = UUID() }
                .onChange(of: appealText) { _ in appealRequestID = UUID() }
                .navigationTitle("Banding Sinar")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Batal") { showAppealSheet = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Kirim") {
                            Task {
                                guard await model.submitRewardAppeal(kind: appealKind, statement: appealText, subjectID: appealSubject, requestID: appealRequestID) else { return }
                                appealSubject = ""
                                appealRequestID = UUID()
                                appealText = ""
                                showAppealSheet = false
                            }
                        }
                        .disabled(model.busy || UUID(uuidString: appealSubject) == nil || appealText.trimmingCharacters(in: .whitespaces).count < 10)
                    }
                }
            }
            .presentationDetents([.medium])
        }
    }
}

/// Displays cryptographic batch proofs (`my_chain_proofs`) and honest on-chain anchoring status.
public struct ChainProofsView: View {
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel

    public init(model: TaneAppModel) { self.model = model }

    public var body: some View {
        IslandAwareScrollScaffold(title: "Bukti Integritas", subtitle: "Bukti kepemilikan produk") {
            TaneCard {
                Text("Setiap bukti memuat hash artefak dan status pencatatan klaim, transfer, atau pemulihan produk.")
                    .font(TaneType.footnote)
                    .foregroundStyle(palette.secondary)
            }

            if model.chainProofs.isEmpty {
                TaneCard {
                    Text("Belum ada batch bukti yang diterbitkan untuk akun ini.")
                        .font(TaneType.subhead)
                        .foregroundStyle(palette.secondary)
                }
            } else {
                ForEach(model.chainProofs) { proof in
                    TaneCard(padding: 14) {
                        HStack {
                            Text(proof.batchKind.capitalized).font(TaneType.headline).foregroundStyle(palette.ink)
                            Spacer()
                            Text(proof.status).font(TaneType.caption).foregroundStyle(palette.tint)
                        }
                        Text(proof.rootHash).font(TaneType.mono).foregroundStyle(palette.secondary).lineLimit(2)
                        Text(proof.createdAt.formatted(date: .abbreviated, time: .shortened))
                            .font(TaneType.caption).foregroundStyle(palette.tertiary)
                    }
                }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.loadChainProofs() }
    }
}
