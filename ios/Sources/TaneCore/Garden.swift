import Foundation

/// Account garden from `my_garden`. A planting cycle belongs to a slot and may have no sensor.
public struct Garden: Decodable, Equatable, Sendable {
    public let sites: [Site]
    public let slots: [Slot]
    public let cycles: [Cycle]

    public init(sites: [Site], slots: [Slot], cycles: [Cycle]) {
        self.sites = sites
        self.slots = slots
        self.cycles = cycles
    }

    public var activeCycles: [Cycle] {
        cycles.filter { $0.endedOn == nil }
    }

    public var openSlots: [Slot] {
        let occupied = Set(activeCycles.map(\.slotID))
        return slots.filter { !occupied.contains($0.id) }
    }

    public struct Site: Decodable, Identifiable, Equatable, Sendable {
        public let id: UUID
        public let name, kind, placement: String
        public let latitude, longitude: Double?

        public var weatherLocation: (latitude: Double, longitude: Double)? {
            guard ["outdoor", "rooftop"].contains(placement), let latitude, let longitude,
                  (-90...90).contains(latitude), (-180...180).contains(longitude) else { return nil }
            return ((latitude * 100).rounded() / 100, (longitude * 100).rounded() / 100)
        }

        public init(id: UUID, name: String, kind: String, placement: String, latitude: Double? = nil, longitude: Double? = nil) {
            self.id = id
            self.name = name
            self.kind = kind
            self.placement = placement
            self.latitude = latitude
            self.longitude = longitude
        }
    }

    public struct Slot: Decodable, Identifiable, Equatable, Sendable {
        public let id, siteID: UUID
        public let name: String
        public let unitID: UUID?
        public let share: Bool

        public init(id: UUID, siteID: UUID, name: String, unitID: UUID? = nil, share: Bool = false) {
            self.id = id
            self.siteID = siteID
            self.name = name
            self.unitID = unitID
            self.share = share
        }

        enum CodingKeys: String, CodingKey {
            case id, name, share
            case siteID = "site_id", unitID = "unit_id"
        }
    }

    public struct Cycle: Decodable, Identifiable, Equatable, Sendable {
        public let id, slotID: UUID
        public let speciesID, plantNumber, code: Int
        public let nickname: String
        /// SQL DATE (yyyy-MM-dd), independent of the phone's time zone.
        public let plantedOn: String
        public let endedOn, outcome: String?
        public let shared: Bool

        public init(
            id: UUID,
            slotID: UUID,
            speciesID: Int,
            plantNumber: Int,
            code: Int,
            nickname: String,
            plantedOn: String,
            endedOn: String? = nil,
            outcome: String? = nil,
            shared: Bool = false
        ) {
            self.id = id
            self.slotID = slotID
            self.speciesID = speciesID
            self.plantNumber = plantNumber
            self.code = code
            self.nickname = nickname
            self.plantedOn = plantedOn
            self.endedOn = endedOn
            self.outcome = outcome
            self.shared = shared
        }

        public var tag: String {
            let prefix = SpeciesCatalog.byCode(speciesID)?.tag ?? "SP\(speciesID)"
            return "\(prefix)-\(plantNumber)"
        }

        public var cropName: String {
            SpeciesCatalog.byCode(speciesID)?.name ?? "Spesies \(speciesID)"
        }

        public func daysSincePlanted(referenceDate: Date = Date(), calendar: Calendar = .current) -> Int {
            guard let start = TaneDates.parseSQLDate(plantedOn, calendar: calendar) else { return 0 }
            let end = endedOn.flatMap { TaneDates.parseSQLDate($0, calendar: calendar) } ?? referenceDate
            let startDay = calendar.startOfDay(for: start)
            let endDay = calendar.startOfDay(for: end)
            return max(0, calendar.dateComponents([.day], from: startDay, to: endDay).day ?? 0)
        }

        enum CodingKeys: String, CodingKey {
            case id, code, nickname, outcome, shared
            case slotID = "slot_id", speciesID = "species_id", plantNumber = "plant_no"
            case plantedOn = "planted_on", endedOn = "ended_on"
        }
    }
}

public struct PhaseSpec: Equatable, Hashable, Sendable {
    public let name: String
    public let start: Int

    public init(name: String, start: Int) {
        self.name = name
        self.start = start
    }
}

public struct SpeciesSpec: Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let speciesID: Int
    public let tag: String
    public let name: String
    public let category: String
    public let form: String
    public let tier: String
    public let generic: Bool
    public let aliases: [String]
    public let latin: String
    public let scene: String?
    public let growthDays: Int
    public let maxDay: Int
    public let phases: [PhaseSpec]

    public var curated: Bool { tier == "kurasi" }
    public var plantable: Bool { scene != nil }

    public init(
        id: String,
        speciesID: Int,
        tag: String,
        name: String,
        category: String,
        form: String,
        tier: String,
        generic: Bool = false,
        aliases: [String],
        latin: String,
        scene: String?,
        growthDays: Int,
        maxDay: Int,
        phases: [PhaseSpec]
    ) {
        self.id = id
        self.speciesID = speciesID
        self.tag = tag
        self.name = name
        self.category = category
        self.form = form
        self.tier = tier
        self.generic = generic
        self.aliases = aliases
        self.latin = latin
        self.scene = scene
        self.growthDays = growthDays
        self.maxDay = maxDay
        self.phases = phases
    }
}

public enum SpeciesCatalog: Sendable {
    private static let learningPhases: [PhaseSpec] = [PhaseSpec(name: "Mengamati", start: 0)]

    public static let all: [SpeciesSpec] = [
        SpeciesSpec(
            id: "cabai",
            speciesID: 1,
            tag: "CB",
            name: "Cabai",
            category: "sayur_buah",
            form: "semak",
            tier: "kurasi",
            aliases: ["cabe", "lombok", "cabai rawit", "cabai merah"],
            latin: "Capsicum annuum",
            scene: "cabai",
            growthDays: 62,
            maxDay: 90,
            phases: [
                PhaseSpec(name: "Awal tanam", start: 0),
                PhaseSpec(name: "Vegetatif", start: 1),
                PhaseSpec(name: "Berbunga", start: 31),
                PhaseSpec(name: "Berbuah", start: 56),
            ]
        ),
        SpeciesSpec(
            id: "bawang",
            speciesID: 2,
            tag: "BM",
            name: "Bawang merah",
            category: "sayur_buah",
            form: "umbi",
            tier: "kurasi",
            aliases: ["bawang", "shallot", "brambang"],
            latin: "Allium cepa var. aggregatum",
            scene: "bawang",
            growthDays: 48,
            maxDay: 65,
            phases: [
                PhaseSpec(name: "Awal tanam", start: 0),
                PhaseSpec(name: "Vegetatif", start: 1),
                PhaseSpec(name: "Pembentukan umbi", start: 26),
                PhaseSpec(name: "Pematangan umbi", start: 51),
            ]
        ),
        SpeciesSpec(
            id: "anggrek",
            speciesID: 3,
            tag: "AB",
            name: "Anggrek bulan",
            category: "hias",
            form: "roset",
            tier: "belajar",
            aliases: ["anggrek", "orchid", "phalaenopsis"],
            latin: "Phalaenopsis amabilis",
            scene: "anggrek",
            growthDays: 120,
            maxDay: 180,
            phases: learningPhases
        ),
        SpeciesSpec(
            id: "peoni",
            speciesID: 4,
            tag: "PN",
            name: "Peoni",
            category: "hias",
            form: "semak",
            tier: "belajar",
            aliases: ["peony", "paeonia", "mawar cina"],
            latin: "Paeonia lactiflora",
            scene: nil,
            growthDays: 120,
            maxDay: 180,
            phases: learningPhases
        ),
        SpeciesSpec(
            id: "hortensia", speciesID: 5, tag: "HT", name: "Hortensia",
            category: "hias", form: "semak", tier: "belajar",
            aliases: ["hortensia", "hydrangea", "kembang bokor", "bunga bokor"], latin: "Hydrangea macrophylla",
            scene: nil, growthDays: 120, maxDay: 180, phases: learningPhases
        ),
        SpeciesSpec(
            id: "bentuk-perdu", speciesID: 101, tag: "PD", name: "Perdu",
            category: "hias", form: "semak", tier: "belajar", generic: true,
            aliases: [], latin: "",
            scene: nil, growthDays: 120, maxDay: 180, phases: learningPhases
        ),
        SpeciesSpec(
            id: "bentuk-daun-lebar", speciesID: 102, tag: "DL", name: "Daun lebar",
            category: "hias", form: "roset", tier: "belajar", generic: true,
            aliases: [], latin: "",
            scene: nil, growthDays: 120, maxDay: 180, phases: learningPhases
        ),
        SpeciesSpec(
            id: "bentuk-daun-tegak", speciesID: 103, tag: "DT", name: "Daun tegak",
            category: "hias", form: "roset", tier: "belajar", generic: true,
            aliases: [], latin: "",
            scene: nil, growthDays: 120, maxDay: 180, phases: learningPhases
        ),
        SpeciesSpec(
            id: "bentuk-menjuntai", speciesID: 104, tag: "MJ", name: "Menjuntai",
            category: "hias", form: "menjuntai", tier: "belajar", generic: true,
            aliases: [], latin: "",
            scene: nil, growthDays: 120, maxDay: 180, phases: learningPhases
        ),
        SpeciesSpec(
            id: "bentuk-berdaging", speciesID: 105, tag: "BD", name: "Berdaging",
            category: "hias", form: "roset", tier: "belajar", generic: true,
            aliases: [], latin: "",
            scene: nil, growthDays: 120, maxDay: 180, phases: learningPhases
        ),
        SpeciesSpec(
            id: "bentuk-berbunga", speciesID: 106, tag: "BB", name: "Berbunga",
            category: "hias", form: "semak", tier: "belajar", generic: true,
            aliases: [], latin: "",
            scene: nil, growthDays: 120, maxDay: 180, phases: learningPhases
        ),
    ]

    public static var plantable: [SpeciesSpec] { all.filter(\.plantable) }
    public static func byID(_ id: String) -> SpeciesSpec? { all.first { $0.id == id } }
    public static func byCode(_ speciesID: Int) -> SpeciesSpec? { all.first { $0.speciesID == speciesID } }

    public static func ofCrop(_ crop: String) -> SpeciesSpec {
        let lower = crop.lowercased()
        if lower.contains("bawang") { return all[1] }
        if lower.contains("anggrek") { return all[2] }
        if lower.contains("peoni") || lower.contains("peony") { return all[3] }
        if all[4].aliases.contains(where: { lower.contains($0) }) { return all[4] }
        if lower.contains("cabai") || lower.contains("cabe") || lower.contains("lombok") || lower.contains("capsicum") {
            return all[0]
        }
        return SpeciesSpec(
            id: "unknown",
            speciesID: 0,
            tag: "",
            name: crop,
            category: "",
            form: "",
            tier: "belajar",
            aliases: [],
            latin: "",
            scene: nil,
            growthDays: 62,
            maxDay: 90,
            phases: learningPhases
        )
    }

    public static func currentPhase(speciesID: Int, day: Int) -> String {
        guard let spec = byCode(speciesID) else { return "Mengamati" }
        return spec.phases.last(where: { day >= $0.start })?.name ?? spec.phases.first?.name ?? "Mengamati"
    }
}
