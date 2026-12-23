import RepCore
import SwiftUI

private struct PhaseHeader: View {
    var name: String, phase: Int, back: () -> Void, skip: () -> Void
    var body: some View {
        HStack {
            Button(action: back) { Image(systemName: "chevron.left").frame(width: 48, height: 48).background(RepColor.surface2, in: .circle) }.accessibilityLabel("Back")
            VStack(spacing: 6) {
                Text(name).repFont(.small).foregroundStyle(RepColor.muted)
                HStack(spacing: 4) { ForEach(0..<3, id: \.self) { i in Capsule().fill(i <= phase ? RepColor.ember : RepColor.surface3).frame(width: 32, height: 4) } }.accessibilityHidden(true)
            }
            .frame(maxWidth: .infinity)
            Button("Skip", action: skip).buttonStyle(.roomy).repFont(.bodyStrong).foregroundStyle(RepColor.ember)
        }
        .buttonStyle(.plain).padding(.top, 8)
    }
}

/// A countdown that ticks itself at zero. It keeps an end time while running, so it stays right in the background.
private struct TimerCard: View {
    var move: Move, total: Int, note: (Int) -> String, color: Color, done: Bool
    var finish: () -> Void
    @State private var left: Int
    @State private var endsAt: Date?

    init(move: Move, total: Int, color: Color, done: Bool, note: @escaping (Int) -> String, finish: @escaping () -> Void) {
        self.move = move; self.total = total; self.color = color; self.done = done; self.note = note; self.finish = finish
        _left = State(initialValue: total)
    }

    var body: some View {
        HStack(spacing: 16) {
            ZStack {
                Ring(progress: done ? 1 : Double(left) / Double(max(1, total)), stroke: 8, color: color)
                Text(mmss(done ? 0 : left)).repFont(.heading).monospacedDigit().dynamicTypeSize(...DynamicTypeSize.xxxLarge)
            }
            .frame(width: 88, height: 88)
            VStack(alignment: .leading, spacing: 4) {
                Text("\(move.name) · \(move.amount)").repFont(.bodyStrong)
                Text(note(left)).repFont(.small).foregroundStyle(RepColor.muted)
                if !done {
                    Button(endsAt != nil ? "Pause" : left < total ? "Resume" : "Start") { endsAt = endsAt == nil ? .now.addingTimeInterval(Double(left)) : nil }
                        .repFont(.bodyStrong).buttonStyle(.roomy(padding: 20)).background(RepColor.surface3, in: .rect(cornerRadius: 12)).padding(.top, 4)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(20).card(24)
        .task(id: endsAt) {
            while let e = endsAt, !Task.isCancelled {
                left = max(0, Int(e.timeIntervalSinceNow.rounded(.up)))
                if left == 0 { endsAt = nil; finish(); return }
                try? await Task.sleep(for: .milliseconds(250))
            }
        }
    }
}

private struct MoveRow: View {
    var move: Move, done: Bool, color: Color
    var toggle: () -> Void
    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                RoundTick(done: done, color: color, label: "\(move.name), \(move.amount)", toggle: toggle)
                VStack(alignment: .leading, spacing: 2) {
                    (Text(move.name).foregroundStyle(done ? RepColor.muted : RepColor.ink) + Text("  \(move.amount)").foregroundStyle(RepColor.ember)).repFont(.bodyStrong).accessibilityHidden(true)
                    Text(move.how).repFont(.small).foregroundStyle(RepColor.muted)
                }
                Spacer(minLength: 0)
            }
            .padding(.vertical, 6).contentShape(.rect).onTapGesture(perform: toggle)
            Rule()
        }
    }
}

struct WarmupView: View {
    @Environment(AppModel.self) private var app
    var sid: Int, name: String, back: () -> Void, start: () -> Void
    @State private var done: Set<Int> = []
    @State private var sets: Set<Int> = []

    var body: some View {
        let moves = app.repo.warmup(sid), cardio = moves.firstIndex { $0.seconds > 0 }, first = app.repo.sessionItems(sid).first
        let warm = first.map(app.repo.warmupSets) ?? []
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                PhaseHeader(name: name, phase: 0, back: back, skip: start)
                Text("Warm-up").repFont(.display).accessibilityAddTraits(.isHeader).padding(.top, 16)
                Text("\(done.count + sets.count) of \(moves.count + warm.count) done · about 10 min").repFont(.body).foregroundStyle(RepColor.muted).padding(.bottom, 16)
                if let c = cardio {
                    TimerCard(move: moves[c], total: moves[c].seconds, color: RepColor.ember, done: done.contains(c), note: { _ in "Ticks itself at 0:00." }) { done.insert(c) }
                }
                SectionLabel("Mobility")
                ForEach(Array(moves.enumerated()), id: \.offset) { i, m in
                    if i != cardio { MoveRow(move: m, done: done.contains(i), color: RepColor.ember) { done.formSymmetricDifference([i]) } }
                }
                if let first {
                    SectionLabel("Warm-up sets · \(first.e.name.lowercased()) · don't count toward progress")
                    HStack(spacing: 12) {
                        ForEach(Array(warm.enumerated()), id: \.offset) { i, w in
                            let on = sets.contains(i)
                            Button { sets.formSymmetricDifference([i]) } label: {
                                VStack(alignment: .leading, spacing: 2) { Text(w.title).repFont(.heading); Text(w.note).repFont(.small).foregroundStyle(RepColor.muted) }
                                    .multilineTextAlignment(.leading).padding(16).card(18, border: on ? RepColor.ember : RepColor.stroke, fill: on ? RepColor.emberSoft : RepColor.surface)
                            }
                            .buttonStyle(.plain).accessibilityAddTraits(on ? .isSelected : [])
                        }
                    }
                }
            }
            .page()
        }
        .safeAreaInset(edge: .bottom, spacing: 0) { BottomBar { PrimaryButton("Start \(first?.e.shortName.lowercased() ?? "session")", action: start) } }
    }
}

struct CooldownView: View {
    @Environment(AppModel.self) private var app
    var sid: Int, name: String, back: () -> Void, finish: () -> Void
    @State private var done: Set<Int> = []

    var body: some View {
        let moves = app.repo.cooldown(sid)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                PhaseHeader(name: name, phase: 2, back: back, skip: finish)
                Text("Cool-down").repFont(.display).accessibilityAddTraits(.isHeader).padding(.top, 16)
                Text("\(done.count) of \(moves.count) done · about 3 min").repFont(.body).foregroundStyle(RepColor.muted).padding(.bottom, 16)
                if let i = moves.indices.first(where: { !done.contains($0) }) {
                    let m = moves[i], each = max(30, m.seconds), side = m.amount.contains("leg") ? "leg" : "side"
                    TimerCard(move: m, total: m.perSide ? each * 2 : each, color: RepColor.rest, done: false, note: { left in
                        if !m.perSide { "Ticks itself at 0:00." } else if left > each { "Left \(side) now, then right. Ticks itself when both finish." } else { "Right \(side) now." }
                    }) { done.insert(i) }
                    .id(i)
                }
                ForEach(Array(moves.enumerated()), id: \.offset) { i, m in
                    MoveRow(move: m, done: done.contains(i), color: RepColor.rest) { done.formSymmetricDifference([i]) }
                }
                .padding(.top, 8)
            }
            .page()
        }
        .safeAreaInset(edge: .bottom, spacing: 0) { BottomBar { PrimaryButton("Finish session", action: finish) } }
    }
}
