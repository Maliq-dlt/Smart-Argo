import Foundation

/// Account garden from my_garden. A planting cycle belongs to a slot and may have no sensor.
public struct Garden: Decodable, Sendable {
    public let sites: [Site]
    public let slots: [Slot]
    public let cycles: [Cycle]

    public struct Site: Decodable, Identifiable, Sendable {
        public let id: UUID
        public let name, kind, placement: String
        public let latitude, longitude: Double?
    }

    public struct Slot: Decodable, Identifiable, Sendable {
        public let id, siteID: UUID
        public let name: String
        public let unitID: UUID?
        public let share: Bool

        enum CodingKeys: String, CodingKey {
            case id, name, share
            case siteID = "site_id", unitID = "unit_id"
        }
    }

    public struct Cycle: Decodable, Identifiable, Sendable {
        public let id, slotID: UUID
        public let speciesID, plantNumber, code: Int
        public let nickname: String
        /// SQL DATE (yyyy-MM-dd), independent of the phone's time zone.
        public let plantedOn: String
        public let endedOn, outcome: String?
        public let shared: Bool

        enum CodingKeys: String, CodingKey {
            case id, code, nickname, outcome, shared
            case slotID = "slot_id", speciesID = "species_id", plantNumber = "plant_no"
            case plantedOn = "planted_on", endedOn = "ended_on"
        }
    }
}
