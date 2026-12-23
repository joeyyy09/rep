import Foundation

/// A calendar day with no time zone, stored as days since 1 January 1970.
public struct Day: Hashable, Comparable, Codable, Sendable {
    public var epoch: Int
    public init(epoch: Int) { self.epoch = epoch }

    /// The local day that `date` falls on.
    public init(_ date: Date, calendar: Calendar = .current) {
        var g = Calendar(identifier: .gregorian)
        g.timeZone = calendar.timeZone
        let c = g.dateComponents([.year, .month, .day], from: date)
        epoch = Day.daysFromCivil(c.year!, c.month!, c.day!)
    }

    public init(from decoder: Decoder) throws { epoch = try decoder.singleValueContainer().decode(Int.self) }
    public func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        try c.encode(epoch)
    }

    /// 1 = Monday … 7 = Sunday.
    public var weekday: Int { (epoch + 3).mod(7) + 1 }
    public var monday: Day { Day(epoch: epoch - (weekday - 1)) }
    public func adding(_ n: Int) -> Day { Day(epoch: epoch + n) }
    public static func < (a: Day, b: Day) -> Bool { a.epoch < b.epoch }

    /// Local midnight at the start of the day (or the first moment that exists, when clocks jump over midnight).
    public func start(_ calendar: Calendar = .current) -> Date {
        var g = Calendar(identifier: .gregorian)
        g.timeZone = calendar.timeZone
        let noon = at(hour: 12, calendar)
        return g.startOfDay(for: noon)
    }

    public func at(hour: Int, _ calendar: Calendar = .current) -> Date {
        var g = Calendar(identifier: .gregorian)
        g.timeZone = calendar.timeZone
        let (y, m, d) = Day.civil(epoch)
        return g.date(from: DateComponents(year: y, month: m, day: d, hour: hour))!
    }

    public var dayOfMonth: Int { Day.civil(epoch).2 }

    // Howard Hinnant's civil-date algorithms.
    static func daysFromCivil(_ y0: Int, _ m: Int, _ d: Int) -> Int {
        let y = m <= 2 ? y0 - 1 : y0
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1
        return era * 146_097 + (yoe * 365 + yoe / 4 - yoe / 100 + doy) - 719_468
    }

    static func civil(_ z0: Int) -> (Int, Int, Int) {
        let z = z0 + 719_468
        let era = (z >= 0 ? z : z - 146_096) / 146_097
        let doe = z - era * 146_097
        let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let m = mp < 10 ? mp + 3 : mp - 9
        return (yoe + era * 400 + (m <= 2 ? 1 : 0), m, doy - (153 * mp + 2) / 5 + 1)
    }
}

public enum DayNames {
    static let shortNames = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
    static let longNames = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
    public static let letters = ["M", "T", "W", "T", "F", "S", "S"]
    public static func short(_ weekday: Int) -> String { shortNames[(weekday - 1).mod(7)] }
    public static func long(_ weekday: Int) -> String { longNames[(weekday - 1).mod(7)] }
}
