import SwiftUI
import TaneCore

struct CareEntrySheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.tanePalette) private var palette
    @ObservedObject var model: TaneAppModel
    let unitID: String
    @State private var kind = "watering"
    @State private var amount: Double?
    @State private var note = ""
    @State private var saving = false
    @State private var failed = false

    var body: some View {
        NavigationStack {
            Form {
                if let unit = model.snapshot.units.first(where: { $0.id == unitID }) {
                    Section(unit.name) {
                        Picker("Jenis kegiatan", selection: $kind) {
                            Text("Siram").tag("watering")
                            Text("Pupuk").tag("fertilizing")
                            Text("Pangkas").tag("pruning")
                            Text("Pengamatan").tag("observation")
                        }
                        if kind == "watering" {
                            WaterVolumeRuler(amount: $amount)
                            TextField("Jumlah air (mL)", value: $amount, format: .number).keyboardType(.decimalPad)
                        }
                        TextField("Catatan singkat (opsional)", text: $note, axis: .vertical).lineLimit(3...6)
                    }
                } else { Text("Pot ini sudah tidak tersedia.") }
                if failed { Text(model.errorMessage ?? "Catatan belum tersimpan. Coba lagi.").foregroundStyle(palette.warn) }
            }
            .disabled(saving)
            .navigationTitle("Catat perawatan")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Batal") { dismiss() }.disabled(saving) }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "Menyimpan…" : "Simpan") {
                        saving = true
                        Task {
                            failed = !(await model.appendCareNote(unitID: unitID, kind: kind, note: note,
                                                                  amountML: kind == "watering" ? amount : nil))
                            saving = false
                            if !failed { dismiss() }
                        }
                    }.disabled(saving || !model.snapshot.units.contains { $0.id == unitID } ||
                               (kind == "watering" && amount.map { $0 > 0 && $0 <= 100000 } != true))
                }
            }
        }
        .interactiveDismissDisabled(saving)
    }
}

struct WaterVolumeRuler: View {
    @Binding var amount: Double?

    var body: some View {
        let shown = max(25, min(100000, amount ?? 250))
        Slider(value: Binding(get: { log(shown / 25) / log(4000.0) },
                              set: { amount = 25 * (pow(4000.0, $0)).rounded() }), in: 0...1)
            .accessibilityLabel("Atur volume siram")
            .accessibilityValue("\(Int(shown)) mL")
    }
}
