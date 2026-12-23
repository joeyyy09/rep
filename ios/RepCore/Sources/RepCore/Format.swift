import Foundation

/// "25", "27.5", "3.75".
public func fmtKg(_ kg: Double) -> String {
    if kg == kg.rounded(.down) { return String(Int(kg)) }
    let r = (kg * 100).rounded() / 100
    return r == r.rounded(.down) ? String(Int(r)) : String(r)
}

public func roundDownToStep(_ kg: Double, _ step: Double) -> Double {
    step <= 0 ? kg : max(0, (kg / step + 1e-9).rounded(.down) * step)
}

public func mmss(_ sec: Int) -> String {
    let s = max(0, sec)
    return String(format: "%d:%02d", s / 60, s % 60)
}

public func restText(_ sec: Int) -> String {
    if sec % 60 == 0 { return "\(sec / 60) min" }
    if sec % 30 == 0 && sec > 60 { return "\(sec / 60)½ min" }
    if sec < 60 { return "\(sec) s" }
    return mmss(sec)
}

/// Grams of protein: "18 g", "7.5 g".
public func fmtG(_ g: Double) -> String {
    g == g.rounded() ? "\(Int(g)) g" : String(format: "%.1f g", g)
}

/// "2,800".
public func grouped(_ n: Int) -> String { n.formatted(.number.grouping(.automatic)) }

public func plural(_ n: Int, _ word: String) -> String { "\(n) \(word)\(n == 1 ? "" : "s")" }

extension Int {
    /// Remainder that is never negative.
    func mod(_ m: Int) -> Int { let r = self % m; return r < 0 ? r + m : r }
    func clamped(_ r: ClosedRange<Int>) -> Int { Swift.min(Swift.max(self, r.lowerBound), r.upperBound) }
}
