import Foundation
import Observation

/// Everything Rep saves.
public struct RepData: Equatable, Sendable {
    public var settings = Settings()
    public var planDays: [Int: PlanDay] = [:]
    public var edits: [String: ExerciseEdit] = [:]
    public var sessions: [Int: Session] = [:]
    public var progress: [String: ProgressState] = [:]
    /// The user's own machine setup ("Seat 4").
    public var machineSettings: [String: String] = [:]
    /// Exercises flagged as painful, and since when.
    public var pain: [String: Date] = [:]
    public var meals: [UUID: MealLog] = [:]
    /// Glasses of water by epoch day.
    public var water: [Int: Int] = [:]
    /// Shopping items ticked, by the epoch day of the week's Monday.
    public var shopping: [Int: Set<String>] = [:]
}

/// Holds the data in memory and saves each change before showing it. Used from the main thread only.
@Observable
public final class Store {
    public private(set) var data = RepData()
    @ObservationIgnored private let db: Database

    /// - Parameter url: the database file, or nil for one in memory.
    public init(url: URL?) throws {
        db = try Database(path: url?.path ?? ":memory:")
        var d = RepData()
        try db.load { kind, id, json in try d.insert(kind: kind, id: id, json: json) }
        data = d
        if d.planDays.isEmpty { try write { $0.planDays = Dictionary(uniqueKeysWithValues: Seed.days.map { ($0.id, $0) }) } }
    }

    /// Changes everything `change` touches, or nothing if it throws or can't be saved.
    @discardableResult
    public func write<T>(_ change: (inout RepData) throws -> T) throws -> T {
        var copy = data
        let result = try change(&copy)
        if copy != data {
            try db.apply(copy.changes(from: data))
            data = copy
        }
        return result
    }
}

private func rows<K: Hashable, V: Codable & Equatable>(_ kind: String, _ old: [K: V], _ new: [K: V], _ id: (K) -> String) throws -> [Database.Change] {
    if old == new { return [] }
    let encoder = JSONEncoder()
    var out: [Database.Change] = []
    for (k, v) in new where old[k] != v { out.append(.init(kind: kind, id: id(k), json: try encoder.encode(v))) }
    for k in old.keys where new[k] == nil { out.append(.init(kind: kind, id: id(k), json: nil)) }
    return out
}

extension RepData {
    func changes(from old: RepData) throws -> [Database.Change] {
        try rows("settings", ["1": old.settings], ["1": settings], { $0 })
            + rows("planDay", old.planDays, planDays, { String($0) })
            + rows("edit", old.edits, edits, { $0 })
            + rows("session", old.sessions, sessions, { String($0) })
            + rows("progress", old.progress, progress, { $0 })
            + rows("machineSetting", old.machineSettings, machineSettings, { $0 })
            + rows("pain", old.pain, pain, { $0 })
            + rows("meal", old.meals, meals, { $0.uuidString })
            + rows("water", old.water, water, { String($0) })
            + rows("shopping", old.shopping, shopping, { String($0) })
    }

    mutating func insert(kind: String, id: String, json: Data) throws {
        func value<T: Decodable>(_ type: T.Type = T.self) throws -> T {
            do { return try JSONDecoder().decode(T.self, from: json) } catch {
                throw DatabaseError(message: "Saved data couldn't be read (\(kind) \(id)).")
            }
        }
        func int() throws -> Int {
            guard let n = Int(id) else { throw DatabaseError(message: "Saved data has a bad id (\(kind) \(id)).") }
            return n
        }
        switch kind {
        case "settings": settings = try value()
        case "planDay": planDays[try int()] = try value()
        case "edit": edits[id] = try value()
        case "session": sessions[try int()] = try value()
        case "progress": progress[id] = try value()
        case "machineSetting": machineSettings[id] = try value()
        case "pain": pain[id] = try value()
        case "meal": if let u = UUID(uuidString: id) { meals[u] = try value() }
        case "water": water[try int()] = try value()
        case "shopping": shopping[try int()] = try value()
        default: break
        }
    }

    public var days: [PlanDay] { planDays.values.sorted { $0.weekday < $1.weekday } }
    /// Finished sessions, newest first.
    public var finished: [Session] {
        sessions.values.filter { $0.endedAt != nil }.sorted { ($0.day, $0.id) > ($1.day, $1.id) }
    }
    public var active: Session? { sessions.values.filter { $0.endedAt == nil }.max { $0.id < $1.id } }

    /// Working sets from the last finished session that logged this exercise, for the "last" column.
    public func lastSets(_ exerciseId: String, excluding sid: Int) -> [SetLog] {
        for s in finished where s.id != sid {
            let done = s.exercises.filter { $0.exerciseId == exerciseId }.flatMap(\.log).filter(\.done)
            if !done.isEmpty { return done.sorted { $0.idx < $1.idx } }
        }
        return []
    }
}
