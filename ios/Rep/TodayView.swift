import RepCore
import SwiftUI

struct TodayView: View {
    @Environment(AppModel.self) private var app
    @State private var pickDay = false

    var body: some View {
        // Reading app.today redraws the page when the day changes.
        let _ = app.today
        let m = app.repo.todayModel(override: app.otherDay)
        let info = m.info, color = RepColor.kind(info.day?.kind ?? "rest")
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("\(info.date.longText) · Week \(info.week)").repFont(.body).foregroundStyle(RepColor.muted).padding(.top, 16)
                header(m, color)
                WeekStrip(week: m.week, today: info.date).padding(.vertical, 16)

                if info.deloadOffer || info.restartOffer { offer(restart: info.restartOffer).padding(.bottom, 12) }

                if let a = m.active {
                    StartButton(title: "Resume \(info.day?.name ?? "")", sub: "\(m.activeDone) of \(m.activeTotal) sets done",
                                progress: Double(m.activeDone) / Double(max(1, m.activeTotal))) { app.cover = .session(a.id) }
                } else if let done = info.doneToday {
                    StartButton(title: "\(info.day?.name ?? "Session") done", sub: "See tonight's summary", progress: 1) { app.cover = .summary(done.id) }
                } else if let day = info.day {
                    StartButton(title: "Start \(day.name)", sub: m.meta, progress: nil) { app.start(day: day.id) }
                } else {
                    RestCard(steps: app.health.connected ? app.health.today?.steps : nil)
                }

                HealthStrip().padding(.top, 12)

                if info.day != nil && info.doneToday == nil {
                    VStack(spacing: 0) {
                        ListRow(lead: "·", title: "Warm-up", trail: "10 min")
                        ForEach(Array(m.rows.enumerated()), id: \.element.id) { i, r in
                            ListRow(lead: "\(i + 1)", color: color, title: r.name, sub: r.scheme, trail: r.kg)
                        }
                        ListRow(lead: "·", title: "Cool-down", trail: "3 min")
                    }
                    .padding(.top, 12)
                }
                if m.active == nil {
                    HStack(spacing: 12) {
                        OutlineButton("Do a different day") { pickDay = true }
                        if let day = info.day {
                            NavigationLink { PlanDayView(dayId: day.id) } label: {
                                Text("Edit this session").repFont(.bodyStrong).frame(maxWidth: .infinity, minHeight: 56)
                                    .overlay { RoundedRectangle(cornerRadius: 16).strokeBorder(RepColor.stroke) }.contentShape(.rect)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.top, 16)
                }
            }
            .page()
        }
        .background(RepColor.ground)
        .toolbar(.hidden, for: .navigationBar)
        .refreshable { await app.health.refreshToday() }
        .sheet(isPresented: $pickDay) { DayPicker(days: m.days, done: info.doneThisWeek).environment(app) }
    }

    private func header(_ m: TodayModel, _ color: Color) -> some View {
        let info = m.info
        let focus: String = if let day = info.day {
            info.shifted ? "\(DayNames.short(info.date.weekday)) · running \(day.name) · \(day.focus.lowercased())" : day.focus
        } else { "Walk, eat, sleep" }
        return HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(info.day?.name ?? (info.doneThisWeek.count >= 6 ? "Week done" : "Rest day")).repFont(.hero).foregroundStyle(color).accessibilityAddTraits(.isHeader)
                Text(focus).repFont(.body).foregroundStyle(RepColor.ink2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: 6) {
                Image(systemName: "flame").foregroundStyle(RepColor.muted)
                Text("\(m.streak)").repFont(.heading)
                Text("week\nstreak").repFont(.small).foregroundStyle(RepColor.muted)
            }
            .padding(.horizontal, 14).padding(.vertical, 10).background(RepColor.surface2, in: .rect(cornerRadius: 28))
            .accessibilityElement(children: .ignore).accessibilityLabel("\(m.streak) week streak")
        }
    }

    private func offer(restart: Bool) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(restart ? "Welcome back" : "Deload week").repFont(.heading)
            Text(restart ? "It's been a week or more. Restart at 90% of your last weights this week?"
                         : "Lighter on purpose: 60% of the weight, 2 sets each, this week only.").repFont(.body).foregroundStyle(RepColor.ink2)
            HStack(spacing: 12) {
                PrimaryButton("Yes, this week") { app.save { restart ? try $0.acceptRestart() : try $0.acceptDeload() } }
                OutlineButton("Not now") { app.save { try $0.dismissOffers() } }
            }
            .padding(.top, 8)
        }
        .padding(16).card(border: RepColor.ember)
    }
}

private struct WeekStrip: View {
    var week: [TodayModel.Disc], today: RepCore.Day
    var body: some View {
        HStack(spacing: 0) {
            ForEach(week) { d in
                let c = RepColor.kind(d.kind), isToday = d.date == today
                VStack(spacing: 4) {
                    Text(d.letter).repFont(.bodyStrong).foregroundStyle(d.done ? RepColor.ground : RepColor.ink)
                        .frame(width: 36, height: 36).background(d.done ? c : .clear, in: .circle).overlay { Circle().strokeBorder(c, lineWidth: 3) }
                    Text("\(d.date.dayOfMonth)").repFont(.small).foregroundStyle(isToday ? RepColor.ink : RepColor.muted)
                }
                .padding(.horizontal, 4).padding(.vertical, 8).background(isToday ? RepColor.surface2 : .clear, in: .rect(cornerRadius: 14))
                .frame(maxWidth: .infinity)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("\(DayNames.long(d.date.weekday)) \(d.date.dayOfMonth), \(d.done ? "done" : d.kind == "rest" ? "rest" : "planned")")
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }
}

private struct StartButton: View {
    var title: String, sub: String, progress: Double?
    var action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).repFont(.title)
                    Text(sub).repFont(.body)
                }
                .foregroundStyle(RepColor.ground).multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading)
                ZStack {
                    if let progress { Ring(progress: progress, stroke: 5, color: RepColor.ground, track: .black.opacity(0.2)) } else { Circle().fill(RepColor.ground) }
                    Image(systemName: progress == 1 ? "checkmark" : "play.fill").foregroundStyle(progress == nil ? RepColor.ember : RepColor.ground)
                }
                .frame(width: 52, height: 52).accessibilityHidden(true)
            }
            .padding(.leading, 20).padding(.trailing, 12).padding(.vertical, 14).background(RepColor.ember, in: .rect(cornerRadius: 24))
        }
        .buttonStyle(.plain)
    }
}

private struct ListRow: View {
    var lead: String, color = RepColor.muted, title: String, sub: String? = nil, trail: String
    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 14) {
                Text(lead).repFont(.heading).foregroundStyle(color).frame(minWidth: 32, minHeight: 32).background(RepColor.surface2, in: .rect(cornerRadius: 8)).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).repFont(.bodyStrong)
                    if let sub { Text(sub).repFont(.small).foregroundStyle(RepColor.muted) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Text(trail).repFont(sub == nil ? .body : .number).foregroundStyle(sub == nil ? RepColor.muted : RepColor.ink)
            }
            .padding(.vertical, 10)
            Rule()
        }
        .accessibilityElement(children: .combine)
    }
}

private struct RestCard: View {
    var steps: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Rest and grow").repFont(.title).foregroundStyle(RepColor.rest)
            Text("Muscle rebuilds today. Walk 20–30 min, eat to your plan, sleep 8 hours.").repFont(.body).foregroundStyle(RepColor.ink2)
            if let steps { Text("\(grouped(steps)) steps so far today.").repFont(.bodyStrong) }
        }
        .padding(20).card(24)
    }
}

/// Today's steps, last night's sleep and resting heart rate; or one row offering to connect.
private struct HealthStrip: View {
    @Environment(AppModel.self) private var app
    @State private var busy = false

    var body: some View {
        if app.health.connected {
            if let t = app.health.today {
                if t.steps == nil && t.sleep == nil && t.resting == nil {
                    Text("Nothing from Apple Health yet today. If you expected some, check what Rep may read in the Health app.")
                        .repFont(.small).foregroundStyle(RepColor.muted).padding(14).card(18)
                } else {
                    HStack(alignment: .top, spacing: 8) {
                        stat("Steps", t.steps.map(grouped))
                        stat("Sleep", t.sleep.map(HealthMath.durationText))
                        stat("Resting HR", t.resting.map { "\($0) bpm" })
                    }
                    .padding(14).card(18)
                }
            }
        } else if app.health.available && !app.settings.healthRowDismissed {
            HStack(spacing: 8) {
                Image(systemName: "heart.fill").foregroundStyle(RepColor.ember).accessibilityHidden(true)
                Text("See steps, sleep and heart rate here").repFont(.small).foregroundStyle(RepColor.ink2).frame(maxWidth: .infinity, alignment: .leading)
                Button("Connect") {
                    busy = true
                    Task { do { try await app.health.connect() } catch { app.alert = error.localizedDescription }; busy = false }
                }
                .repFont(.bodyStrong).foregroundStyle(RepColor.ember).disabled(busy)
                Button { app.set { $0.healthRowDismissed = true } } label: { Image(systemName: "xmark").foregroundStyle(RepColor.muted) }
                    .accessibilityLabel("Hide the Apple Health row")
            }
            .buttonStyle(.roomy).padding(.leading, 14).card(18)
        }
    }

    private func stat(_ name: String, _ value: String?) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(name).repFont(.small).foregroundStyle(RepColor.muted)
            Text(value ?? "No data").repFont(value == nil ? .body : .bodyStrong).foregroundStyle(value == nil ? RepColor.muted : RepColor.ink)
        }
        .frame(maxWidth: .infinity, alignment: .leading).accessibilityElement(children: .combine)
    }
}

private struct DayPicker: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    var days: [PlanDay], done: [Int]
    var body: some View {
        NavigationStack {
            List(days.filter { $0.kind != "rest" }) { d in
                Button { app.otherDay = d.id; dismiss() } label: {
                    HStack(spacing: 12) {
                        Circle().fill(RepColor.kind(d.kind)).frame(width: 12, height: 12)
                        Text(d.name).repFont(.bodyStrong).foregroundStyle(RepColor.ink)
                        Spacer()
                        Text(done.contains(d.id) ? "done this week" : DayNames.short(d.weekday)).repFont(.small).foregroundStyle(RepColor.muted)
                    }
                    .frame(minHeight: 44)
                }
                .listRowBackground(RepColor.surface3)
            }
            .scrollContentBackground(.hidden)
            .navigationTitle("Run a different session").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Back to plan") { app.otherDay = nil; dismiss() } }
            }
        }
        .presentationDetents([.medium, .large]).sheetStyle()
    }
}
