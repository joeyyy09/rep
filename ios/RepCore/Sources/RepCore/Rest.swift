import Foundation

/// A running rest between sets. It stores when the rest ends, so it stays right if the app is closed or killed.
public struct RestState: Codable, Equatable, Sendable {
    public var endsAt: Date
    public var totalSec: Int
    /// "Chest press · set 1 of 2 done"
    public var title: String
    /// "set 2"
    public var next: String
    /// "25 kg × 8–10"
    public var nextDetail: String
    public var setup: String
    public var sessionId: Int
    public init(endsAt: Date, totalSec: Int, title: String, next: String, nextDetail: String, setup: String, sessionId: Int) {
        self.endsAt = endsAt; self.totalSec = totalSec; self.title = title; self.next = next
        self.nextDetail = nextDetail; self.setup = setup; self.sessionId = sessionId
    }

    public func leftSec(_ now: Date) -> Int { max(0, Int(endsAt.timeIntervalSince(now).rounded(.up))) }

    /// +15 s or −15 s. The "of 2:00" total only grows when the rest goes past it; −15 s just moves the ring.
    public func adjusted(by sec: Int, now: Date) -> RestState {
        var s = self
        s.endsAt = max(endsAt.addingTimeInterval(Double(sec)), now)
        s.totalSec = max(totalSec, Int(s.endsAt.timeIntervalSince(now)))
        return s
    }

    public enum Status: Equatable { case running, justEnded, over }

    /// What to do with a stored rest when the app comes back. "Go" is only worth showing for a minute.
    public func status(_ now: Date) -> Status {
        if endsAt > now { return .running }
        return now.timeIntervalSince(endsAt) <= 60 ? .justEnded : .over
    }
}

/// The sounds Rep makes at the end of a rest, built in code so no audio files are needed.
public enum Chime {
    /// Two short rising notes, 16-bit mono WAV.
    public static let tone = wav(notes: [(880, 0.16), (0, 0.06), (1175, 0.28)], volume: 0.5)
    /// Silence. A notification with a silent sound buzzes without making a noise.
    public static let silence = wav(notes: [(0, 0.5)], volume: 0)

    static func wav(notes: [(hz: Double, sec: Double)], volume: Double) -> Data {
        let rate = 44_100
        var pcm = Data()
        for n in notes {
            let count = Int(n.sec * Double(rate))
            for i in 0..<count {
                let t = Double(i) / Double(rate)
                // Fade in and out so notes don't click.
                let fade = min(1, min(t, n.sec - t) / 0.01)
                pcm.append(int16: Int16(sin(2 * .pi * n.hz * t) * volume * fade * 32_000))
            }
        }
        var d = Data("RIFF".utf8)
        d.append(int32: UInt32(36 + pcm.count)); d.append(Data("WAVEfmt ".utf8))
        d.append(int32: 16); d.append(int16: 1); d.append(int16: 1)
        d.append(int32: UInt32(rate)); d.append(int32: UInt32(rate * 2)); d.append(int16: 2); d.append(int16: 16)
        d.append(Data("data".utf8)); d.append(int32: UInt32(pcm.count)); d.append(pcm)
        return d
    }
}

private extension Data {
    mutating func append(int16 v: Int16) { Swift.withUnsafeBytes(of: v.littleEndian) { append(contentsOf: $0) } }
    mutating func append(int32 v: UInt32) { Swift.withUnsafeBytes(of: v.littleEndian) { append(contentsOf: $0) } }
}
