import RepCore
import SwiftUI

struct SummaryView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var phase
    var sid: Int
    @State private var heart: HeartStats?
    @State private var heartRead = false

    var body: some View {
        if let sum = app.repo.summary(sid) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(DayNames.long(sum.session.day.weekday)) · \(sum.day?.name ?? "") · Week \(sum.session.week)").repFont(.body).foregroundStyle(RepColor.muted)
                        Text("Session done").repFont(.display).accessibilityAddTraits(.isHeader)
                    }
                    .padding(.top, 24)
                    HStack(alignment: .top, spacing: 10) {
                        stat("\(sum.minutes) min", "Time")
                        stat("\(sum.workingSets)", "Working sets")
                        stat(grouped(Int(sum.kgLifted)), "kg lifted")
                    }
                    result(sum)
                    if app.health.connected && heartRead { heartCard }
                    if !sum.next.isEmpty { nextTime(sum) }
                    Text("Have your after-gym snack, then get some sleep.").repFont(.body).foregroundStyle(RepColor.ink2)
                }
                .page()
            }
            .background(RepColor.ground)
            .safeAreaInset(edge: .bottom, spacing: 0) { BottomBar { PrimaryButton("Done") { app.cover = nil } } }
            // Watches often sync a few minutes late, so this is read again whenever the summary is opened.
            .task(id: phase) {
                guard phase == .active else { return }
                heart = await app.health.sessionHeart(sum.session)
                heartRead = true
            }
        } else {
            VStack { Text("That session isn't here any more.").repFont(.body); PrimaryButton("Done") { app.cover = nil } }.padding(24)
        }
    }

    private func stat(_ value: String, _ label: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value).repFont(.title).lineLimit(1).minimumScaleFactor(0.6)
            Text(label).repFont(.small).foregroundStyle(RepColor.muted)
        }
        .padding(14).card(18).accessibilityElement(children: .combine)
    }

    private func result(_ s: Summary) -> some View {
        let logged = "\(plural(s.exercisesLogged, "exercise")) logged"
        let (icon, title, text) = s.baseline
            ? ("waveform.path.ecg", "Baseline set · \(logged)", "Every number from tonight is your starting point. Records start counting next session.")
            : s.records.isEmpty ? ("trophy", logged, "No new records tonight. Consistency is what builds it.")
            : ("trophy.fill", plural(s.records.count, "new record"), s.records.joined(separator: " · "))
        return HStack(alignment: .top, spacing: 14) {
            Image(systemName: icon).foregroundStyle(RepColor.ember).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) { Text(title).repFont(.bodyStrong); Text(text).repFont(.small).foregroundStyle(RepColor.muted) }
        }
        .padding(16).card(border: RepColor.ember)
    }

    private var heartCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Heart rate").repFont(.bodyStrong)
            if let heart {
                HStack(spacing: 24) {
                    Text("\(heart.average) bpm average").repFont(.body)
                    Text("\(heart.peak) bpm peak").repFont(.body)
                }
                Text("From Apple Health, between the start and end of this session.").repFont(.small).foregroundStyle(RepColor.muted)
            } else {
                Text("No heart rate for this session yet. If you wore a watch, it may still be syncing; open this summary again later.").repFont(.small).foregroundStyle(RepColor.muted)
            }
        }
        .padding(16).card()
    }

    private func nextTime(_ s: Summary) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Next time").repFont(.bodyStrong).accessibilityAddTraits(.isHeader)
            ForEach(Array(s.next.enumerated()), id: \.offset) { _, n in
                HStack(alignment: .firstTextBaseline) {
                    (Text("\(n.name) · ").foregroundStyle(RepColor.ink2) + Text(n.day).foregroundStyle(RepColor.muted)).repFont(.body)
                    Spacer()
                    Text(n.change).repFont(.bodyStrong).foregroundStyle(n.up ? RepColor.ember : RepColor.ink2).multilineTextAlignment(.trailing)
                }
                .accessibilityElement(children: .combine)
            }
            if s.session.week <= 2 { Text("Weeks 1–2 are ramp-in: 2 working sets each. Week 3 goes to full sets.").repFont(.small).foregroundStyle(RepColor.muted) }
        }
        .padding(16).card()
    }
}
