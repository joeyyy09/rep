import Foundation

/// A personal meal plan, loaded from a JSON file the user picks. It never ships with the app: see README → "Your meal plan".
public struct MealPlan: Equatable, Sendable {
    public var name: String
    public var kcalTarget: Int
    public var proteinTarget: Int
    /// 1 = Monday … 7 = Sunday.
    public var days: [Int: Day]
    public var recipes: [Recipe]
    public var quickAdd: [Food]
    public var shopping: [ShopItem]

    public func recipe(_ id: String) -> Recipe? { recipes.first { $0.id == id } }

    public struct Day: Equatable, Sendable { public var note: String, meals: [Meal] }

    public struct Meal: Equatable, Sendable {
        public var slot: String, time: String, name: String
        public var kcal: Int, protein: Double
        public var tag: String?, recipe: String?
        /// Eaten out or unknown: counts nothing until logged with Quick add.
        public var logLater: Bool
        public var key: String { "\(slot)|\(name)" }
    }

    public struct Recipe: Identifiable, Equatable, Sendable {
        public var id: String, name: String, whenText: String, serving: String
        public var kcal: Int, protein: Double, minutes: Int
        public var batch: String?
        public var ingredients: [Ingredient]
        public var steps: [String]
    }

    public struct Ingredient: Equatable, Sendable { public var what: String, kcal: Int?, protein: Double? }
    public struct Food: Equatable, Sendable {
        public var name: String, kcal: Int, protein: Double
        public init(name: String, kcal: Int, protein: Double) { self.name = name; self.kcal = kcal; self.protein = protein }
    }
    public struct ShopItem: Equatable, Sendable { public var item: String, why: String }
}

public struct MealPlanError: LocalizedError, Equatable {
    public var message: String
    public init(_ message: String) { self.message = message }
    public var errorDescription: String? { message }
}

/// Same format and checks as data/MealPlan.kt.
public enum MealPlanParser {
    public static func parse(_ data: Data) throws -> MealPlan {
        var file = data
        if file.starts(with: [0xEF, 0xBB, 0xBF]) { file = Data(file.dropFirst(3)) }
        guard let any = try? JSONSerialization.jsonObject(with: file, options: [.json5Allowed]), let dict = any as? [String: Any] else {
            throw MealPlanError("That file isn't JSON.")
        }
        let o = Obj(dict)
        guard o.string("format") == "rep-meal-plan" else {
            throw MealPlanError("That JSON isn't a Rep meal plan (\"format\": \"rep-meal-plan\" is missing).")
        }
        var days: [Int: MealPlan.Day] = [:]
        for d in try o.requiredList("days") {
            let wd = try d.needInt("weekday")
            guard (1...7).contains(wd) else { throw MealPlanError("Day \(wd): weekday must be 1 (Mon) to 7 (Sun).") }
            days[wd] = MealPlan.Day(note: d.string("note"), meals: try d.requiredList("meals").map { m in
                MealPlan.Meal(slot: try m.need("slot"), time: m.string("time"), name: try m.need("name"), kcal: m.int("kcal"),
                              protein: m.double("protein"), tag: m.optional("tag"), recipe: m.optional("recipe"), logLater: m.bool("logLater"))
            })
        }
        var recipes: [MealPlan.Recipe] = []
        for r in try o.list("recipes") {
            let recipe = MealPlan.Recipe(
                id: try r.need("id"), name: try r.need("name"), whenText: r.string("when"), serving: r.string("serving"),
                kcal: r.int("kcal"), protein: r.double("protein"), minutes: r.int("minutes"), batch: r.optional("batch"),
                ingredients: try r.list("ingredients").map {
                    .init(what: try $0.need("what"), kcal: $0.has("kcal") ? try $0.needInt("kcal") : nil,
                          protein: $0.has("protein") ? try $0.needDouble("protein") : nil)
                },
                steps: r.strings("steps"))
            // A repeated id: the later one wins, in the first one's place.
            if let i = recipes.firstIndex(where: { $0.id == recipe.id }) { recipes[i] = recipe } else { recipes.append(recipe) }
        }
        let ids = Set(recipes.map(\.id))
        for wd in days.keys.sorted() {
            if let bad = days[wd]!.meals.compactMap(\.recipe).first(where: { !ids.contains($0) }) {
                throw MealPlanError("A meal points to recipe \"\(bad)\", which isn't in \"recipes\".")
            }
        }
        let targets = (o.raw["targets"] as? [String: Any]).map(Obj.init)
        return MealPlan(
            name: o.has("name") ? o.string("name") : "Meal plan",
            kcalTarget: targets?.int("kcal", or: 2800) ?? 2800, proteinTarget: targets?.int("protein", or: 120) ?? 120,
            days: days, recipes: recipes,
            quickAdd: try o.list("quickAdd").map { .init(name: try $0.need("name"), kcal: try $0.needInt("kcal"), protein: $0.double("protein")) },
            shopping: try o.list("shopping").map { .init(item: try $0.need("item"), why: $0.string("why")) })
    }

    /// Reads values the way Android's JSONObject does: "520" counts as a number and 520 as text.
    private struct Obj {
        var raw: [String: Any]
        init(_ raw: [String: Any]) { self.raw = raw }

        func has(_ k: String) -> Bool { raw[k] != nil && !(raw[k] is NSNull) }
        private func text(_ v: Any?) -> String? {
            if let s = v as? String { return s }
            if let n = v as? NSNumber { return CFGetTypeID(n) == CFBooleanGetTypeID() ? (n.boolValue ? "true" : "false") : n.stringValue }
            return nil
        }
        private func number(_ v: Any?) -> Double? {
            if let n = v as? NSNumber, CFGetTypeID(n) != CFBooleanGetTypeID() { return n.doubleValue }
            guard let s = v as? String, let d = Double(s.trimmingCharacters(in: .whitespaces)), d.isFinite else { return nil }
            return d
        }
        private func whole(_ v: Any?) -> Int? { number(v).map { Int(min(max($0, -2_147_483_648), 2_147_483_647)) } }

        func string(_ k: String) -> String { text(raw[k]) ?? "" }
        func optional(_ k: String) -> String? { text(raw[k]).flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 } }
        func int(_ k: String, or d: Int = 0) -> Int { whole(raw[k]) ?? d }
        func double(_ k: String) -> Double { number(raw[k]) ?? 0 }
        func bool(_ k: String) -> Bool { (raw[k] as? Bool) ?? (text(raw[k])?.lowercased() == "true") }
        func strings(_ k: String) -> [String] { (raw[k] as? [Any] ?? []).compactMap(text) }

        func need(_ k: String) throws -> String {
            guard let s = text(raw[k]) else { throw missing(k) }
            return s
        }
        func needInt(_ k: String) throws -> Int {
            guard let n = whole(raw[k]) else { throw missing(k) }
            return n
        }
        func needDouble(_ k: String) throws -> Double {
            guard let n = number(raw[k]) else { throw missing(k) }
            return n
        }
        private func missing(_ k: String) -> MealPlanError {
            MealPlanError(has(k) ? "\"\(k)\" has a value Rep can't use." : "Couldn't read that file: No value for \(k)")
        }

        func requiredList(_ k: String) throws -> [Obj] {
            guard raw[k] is [Any] else { throw MealPlanError("The plan has no \"\(k)\" list.") }
            return try list(k)
        }
        func list(_ k: String) throws -> [Obj] {
            try (raw[k] as? [Any] ?? []).enumerated().map { i, v in
                guard let d = v as? [String: Any] else { throw MealPlanError("Item \(i + 1) in \"\(k)\" isn't an object.") }
                return Obj(d)
            }
        }
    }
}

/// Keeps the imported plan in the app's own folder.
public final class MealPlanStore {
    private let file: URL
    public private(set) var plan: MealPlan?

    public init(folder: URL) {
        file = folder.appendingPathComponent("meal-plan.json")
        plan = (try? Data(contentsOf: file)).flatMap { try? MealPlanParser.parse($0) }
    }

    /// Checks first: a bad file never replaces a good plan.
    @discardableResult
    public func load(_ data: Data) throws -> MealPlan {
        let p = try MealPlanParser.parse(data)
        try data.write(to: file, options: .atomic)
        plan = p
        return p
    }
}

/// One day on the Eat tab.
public struct EatModel {
    public var plan: MealPlan
    public var date: Day
    public var logs: [MealLog]
    public var water: Int

    public var meals: [MealPlan.Meal] { plan.days[date.weekday]?.meals ?? [] }
    public var note: String { plan.days[date.weekday]?.note ?? "" }
    public var kcal: Int { logs.reduce(0) { $0 + $1.kcal } }
    public var protein: Double { logs.reduce(0) { $0 + $1.protein } }
    public var extras: [MealLog] { logs.filter { $0.planKey == nil } }
    public func eaten(_ m: MealPlan.Meal) -> Bool { logs.contains { $0.planKey == m.key } }
    /// What an unplanned meal must cover: the target minus the rest of the day's plan and any extras.
    public var remainingKcal: Int {
        max(0, plan.kcalTarget - meals.filter { !$0.logLater }.reduce(0) { $0 + $1.kcal } - extras.reduce(0) { $0 + $1.kcal })
    }
    public var remainingProtein: Double {
        max(0, Double(plan.proteinTarget) - meals.filter { !$0.logLater }.reduce(0) { $0 + $1.protein } - extras.reduce(0) { $0 + $1.protein })
    }
}

extension Repo {
    public func eatModel(_ plan: MealPlan, _ date: Day) -> EatModel {
        EatModel(plan: plan, date: date, logs: store.data.meals.values.filter { $0.day == date }.sorted { $0.at < $1.at },
                 water: store.data.water[date.epoch] ?? 0)
    }

    public func toggleMeal(_ m: MealPlan.Meal, _ date: Day) throws {
        try store.write { d in
            let eaten = d.meals.values.filter { $0.day == date && $0.planKey == m.key }
            if eaten.isEmpty { add(&d, .init(day: date, planKey: m.key, name: m.name, kcal: m.kcal, protein: m.protein, at: now())) }
            for l in eaten { d.meals[l.id] = nil }
        }
    }
    private func add(_ d: inout RepData, _ l: MealLog) { d.meals[l.id] = l }
    public func quickAdd(_ f: MealPlan.Food, _ date: Day) throws {
        try store.write { add(&$0, .init(day: date, planKey: nil, name: f.name, kcal: f.kcal, protein: f.protein, at: now())) }
    }
    public func removeMeal(_ id: UUID) throws { try store.write { $0.meals[id] = nil } }
    public func addWater(_ delta: Int, _ date: Day) throws {
        try store.write { $0.water[date.epoch] = (($0.water[date.epoch] ?? 0) + delta).clamped(0...20) }
    }
    public func toggleShopping(_ item: String, week monday: Day) throws {
        try store.write { d in
            if d.shopping[monday.epoch, default: []].remove(item) == nil { d.shopping[monday.epoch, default: []].insert(item) }
        }
    }
}
