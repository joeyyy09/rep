import Charts
import RepCore
import SwiftUI

/// Health trends for now. Strength charts and history come later, as on Android.
struct ProgressTab: View {
    @Environment(AppModel.self) private var app
    @State private var busy = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Progress").repFont(.display).accessibilityAddTraits(.isHeader).padding(.top, 16)
                Text("Strength charts and history come later. Every set you log now is already saved for them.").repFont(.body).foregroundStyle(RepColor.muted)
                if !app.health.available {
                    Text("This device has no Apple Health, so there are no health trends to show.").repFont(.body).foregroundStyle(RepColor.muted)
                } else if !app.health.connected {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Connect Apple Health").repFont(.heading)
                        Text("See a week of steps, sleep and resting heart rate, and a month of bodyweight. It stays on your phone.").repFont(.body).foregroundStyle(RepColor.muted)
                        PrimaryButton("Connect") {
                            busy = true
                            Task { do { try await app.health.connect() } catch { app.alert = error.localizedDescription }; busy = false }
                        }
                        .disabled(busy)
                    }
                    .padding(20).card()
                } else if let t = app.health.trends {
                    WeightOffer()
                    TrendCard(title: "Steps", span: "last 7 days", days: t.steps, bars: true, average: HealthMath.average(t.steps, except: t.today), averageNote: "a day, not counting today") { "\(grouped(Int($0)))" }
                    TrendCard(title: "Sleep", span: "last 7 nights", days: t.sleep, bars: true, average: HealthMath.average(t.sleep), averageNote: "a night") { HealthMath.durationText($0 * 3600) }
                    TrendCard(title: "Resting heart rate", span: "last 7 days", days: t.resting, bars: false, average: HealthMath.average(t.resting), averageNote: "average") { "\(Int($0.rounded())) bpm" }
                    TrendCard(title: "Bodyweight", span: "last 30 days", days: t.weight, bars: false, average: t.weight.last { $0.value != nil }?.value, averageNote: "latest", goal: app.settings.goal) { "\(fmtKg(($0 * 10).rounded() / 10)) kg" }
                }
            }
            .page()
        }
        .background(RepColor.ground).toolbar(.hidden, for: .navigationBar)
        .task { await app.health.refreshTrends() }
        .refreshable { await app.health.refreshTrends() }
    }
}

private struct TrendCard: View {
    var title: String, span: String, days: [DayValue], bars: Bool
    var average: Double?, averageNote: String
    var goal: Double?
    var text: (Double) -> String

    var body: some View {
        let points = days.filter { $0.value != nil }
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).repFont(.heading).accessibilityAddTraits(.isHeader)
                Spacer()
                Text(span).repFont(.small).foregroundStyle(RepColor.muted)
            }
            if points.isEmpty {
                Text("No data. Either there isn't any, or Rep isn't allowed to read it (Health app › your picture › Apps › Rep).").repFont(.small).foregroundStyle(RepColor.muted)
            } else {
                if let average {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(text(average)).repFont(.number)
                        Text(averageNote).repFont(.small).foregroundStyle(RepColor.muted)
                    }
                }
                Chart {
                    ForEach(points) { p in
                        let x = PlottableValue.value("Day", p.day.at(hour: 12), unit: .day)
                        let y = PlottableValue.value(title, p.value ?? 0)
                        if bars { BarMark(x: x, y: y).foregroundStyle(RepColor.ember).cornerRadius(4).accessibilityLabel(p.day.longText).accessibilityValue(text(p.value ?? 0)) } else {
                            LineMark(x: x, y: y).foregroundStyle(RepColor.ember)
                            PointMark(x: x, y: y).foregroundStyle(RepColor.ember).symbolSize(30).accessibilityLabel(p.day.longText).accessibilityValue(text(p.value ?? 0))
                        }
                    }
                    if let goal { RuleMark(y: .value("Goal", goal)).foregroundStyle(RepColor.muted).lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4])).annotation(position: .top, alignment: .leading) { Text("Goal \(fmtKg(goal)) kg").repFont(.tiny).foregroundStyle(RepColor.muted) } }
                }
                // Days without data keep their place on the axis as a gap.
                .chartXScale(domain: days.first!.day.start()...days.last!.day.adding(1).start())
                .chartYScale(domain: .automatic(includesZero: bars))
                .chartXAxis {
                    AxisMarks(values: .stride(by: .day, count: days.count > 7 ? 7 : 1)) { _ in
                        AxisValueLabel(format: days.count > 7 ? .dateTime.day().month(.abbreviated) : .dateTime.weekday(.narrow), centered: days.count <= 7)
                    }
                }
                .chartYAxis { AxisMarks(values: .automatic(desiredCount: 3)) { AxisGridLine().foregroundStyle(RepColor.line); AxisValueLabel() } }
                .frame(height: 140)
            }
        }
        .padding(16).card()
    }
}
