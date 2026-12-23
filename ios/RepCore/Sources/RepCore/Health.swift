import Foundation

// Pure sums for Apple Health data. The rules match app/rep/health/HealthLogic.kt on Android.

/// One value at one moment: a resting heart rate in bpm, or a bodyweight in kg.
public struct Reading: Equatable, Sendable {
    public var at: Date, value: Double
    public init(at: Date, value: Double) { self.at = at; self.value = value }
}

/// One stretch from the sleep log. `source` is the app or device that wrote it.
public struct SleepSample: Equatable, Sendable {
    public enum Kind: Sendable { case asleep, stage, awake }
    public var start: Date, end: Date, kind: Kind, source: String
    /// `kind`: `.asleep` for plain sleep, `.stage` for core, deep or REM.
    public init(start: Date, end: Date, kind: Kind, source: String) { self.start = start; self.end = end; self.kind = kind; self.source = source }
}

/// `value` is nil when there is no data for that day: never show it as 0.
public struct DayValue: Identifiable, Equatable, Sendable {
    public var day: Day, value: Double?
    public init(day: Day, value: Double?) { self.day = day; self.value = value }
    public var id: Int { day.epoch }
}

public struct HeartStats: Equatable, Sendable {
    public var average: Int, peak: Int
    public init(average: Int, peak: Int) { self.average = average; self.peak = peak }
}

public enum HealthMath {
    /// Waking for up to this long keeps it one night's sleep; a longer gap makes it a separate nap.
    static let nightGap: TimeInterval = 120 * 60

    /// Local midnight to local midnight, so days with a clock change are 23 or 25 hours long.
    public static func dayRange(_ day: Day, _ cal: Calendar = .current) -> DateInterval {
        DateInterval(start: day.start(cal), end: day.adding(1).start(cal))
    }

    /// The last `n` days, oldest first, ending with `today`.
    public static func lastDays(_ today: Day, _ n: Int) -> [Day] { (0..<n).reversed().map { today.adding(-$0) } }

    /// Sleep counts as the night before `day` from 6 PM to 6 PM.
    public static func nightRange(_ day: Day, _ cal: Calendar = .current) -> DateInterval {
        DateInterval(start: day.adding(-1).at(hour: 18, cal), end: day.at(hour: 18, cal))
    }

    /// Time asleep in the night that ended on `day`, or nil if none was recorded. Naps are left out and time awake is
    /// taken off. When a phone and a watch both recorded the night only one is used: with stages first, then the longer.
    public static func nightSleep(_ day: Day, _ samples: [SleepSample], _ cal: Calendar = .current) -> TimeInterval? {
        let night = nightRange(day, cal)
        var best: (staged: Bool, time: TimeInterval)?
        for list in Dictionary(grouping: samples.filter { $0.end > $0.start }, by: \.source).values {
            let sleep = list.filter { $0.kind != .awake }.map { DateInterval(start: $0.start, end: $0.end) }
            let awake = list.filter { $0.kind == .awake }.map { DateInterval(start: $0.start, end: $0.end) }
            let time = blocks(sleep)
                .filter { b in
                    let mid = b.first!.start.addingTimeInterval((b.map(\.end).max()!.timeIntervalSince(b.first!.start)) / 2)
                    return mid >= night.start && mid < night.end
                }
                .map { covered(subtracting(awake, from: $0)) }.max() ?? 0
            let c = (staged: list.contains { $0.kind == .stage }, time: time)
            if time > 0, best == nil || (c.staged ? 1 : 0, c.time) > (best!.staged ? 1 : 0, best!.time) { best = c }
        }
        return best?.time
    }

    /// Groups sleep with only short gaps between into nights and naps.
    private static func blocks(_ list: [DateInterval]) -> [[DateInterval]] {
        var out: [[DateInterval]] = []
        var end = Date.distantPast
        for s in list.sorted(by: { $0.start < $1.start }) {
            if out.isEmpty || s.start.timeIntervalSince(end) > nightGap { out.append([s]) } else { out[out.count - 1].append(s) }
            end = max(end, s.end)
        }
        return out
    }

    private static func subtracting(_ cuts: [DateInterval], from list: [DateInterval]) -> [DateInterval] {
        let cuts = cuts.sorted { $0.start < $1.start }
        return list.flatMap { s -> [DateInterval] in
            var out: [DateInterval] = [], from = s.start
            for c in cuts where c.end > s.start && c.start < s.end {
                if c.start > from { out.append(DateInterval(start: from, end: c.start)) }
                from = max(from, c.end)
            }
            if s.end > from { out.append(DateInterval(start: from, end: s.end)) }
            return out
        }
    }

    /// Total time covered, counting overlaps once.
    private static func covered(_ list: [DateInterval]) -> TimeInterval {
        var total: TimeInterval = 0, end = Date.distantPast
        for s in list.sorted(by: { $0.start < $1.start }) where s.end > end {
            total += s.end.timeIntervalSince(max(s.start, end))
            end = s.end
        }
        return total
    }

    /// Average of the readings on each local day.
    public static func dailyAverage(_ days: [Day], _ readings: [Reading], _ cal: Calendar = .current) -> [DayValue] {
        let by = Dictionary(grouping: readings) { Day($0.at, calendar: cal) }
        return days.map { d in DayValue(day: d, value: by[d].map { l in l.reduce(0) { $0 + $1.value } / Double(l.count) }) }
    }

    /// The last reading on each local day.
    public static func dailyLast(_ days: [Day], _ readings: [Reading], _ cal: Calendar = .current) -> [DayValue] {
        let by = Dictionary(grouping: readings) { Day($0.at, calendar: cal) }
        return days.map { DayValue(day: $0, value: by[$0].flatMap(latest)?.value) }
    }

    public static func latest(_ readings: [Reading]) -> Reading? { readings.max { $0.at < $1.at } }

    /// Average over the days that have data; nil if none do. Leave `except` out (today isn't over yet).
    public static func average(_ days: [DayValue], except: Day? = nil) -> Double? {
        let v = days.filter { $0.day != except }.compactMap(\.value)
        return v.isEmpty ? nil : v.reduce(0, +) / Double(v.count)
    }

    static func kg(_ v: Double) -> Double { (v * 10).rounded() / 10 }

    /// The bodyweight to offer: measured after the one in Settings was set, and different from it. nil = nothing to offer.
    public static func weightOffer(settingsKg: Double, settingsAt: Date?, latest: Reading?) -> Reading? {
        guard let latest, (20...400).contains(latest.value), latest.at > settingsAt ?? .distantPast,
              abs(kg(latest.value) - settingsKg) >= 0.05 else { return nil }
        return Reading(at: latest.at, value: kg(latest.value))
    }

    /// The same id for the same session however often it is saved. The start time keeps it unique after a reinstall.
    public static func workoutId(_ s: Session) -> String { "rep-session-\(Int((s.startedAt.timeIntervalSince1970 * 1000).rounded()))" }

    /// Finished sessions still to be saved to Apple Health: ended after the toggle was turned on, and not saved yet.
    public static func unsent(_ d: RepData) -> [Session] {
        guard let since = d.settings.healthSendSince else { return [] }
        return d.finished.filter { s in s.healthSavedAt == nil && s.endedAt! >= since && s.endedAt! > s.startedAt }
    }

    public static func durationText(_ t: TimeInterval) -> String { "\(Int(t) / 3600) h \(Int(t) / 60 % 60) min" }
}

extension Repo {
    public func useWeight(_ r: Reading) throws { try updateSettings { $0.bodyweight = r.value; $0.bodyweightAt = r.at } }
    public func markSentToHealth(_ sid: Int) throws { try store.write { d in if d.sessions[sid] != nil { d.sessions[sid]!.healthSavedAt = now() } } }
}
