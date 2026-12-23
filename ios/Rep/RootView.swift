import RepCore
import SwiftUI

struct RootView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.scenePhase) private var phase

    var body: some View {
        @Bindable var app = app
        Group {
            if app.settings.onboarded { MainTabs() } else { SetupView() }
        }
        .foregroundStyle(RepColor.ink)
        .background(RepColor.ground)
        .fullScreenCover(item: $app.cover) { c in
            Group {
                switch c {
                case .session(let sid): SessionView(sid: sid)
                case .summary(let sid): SummaryView(sid: sid)
                }
            }
            .environment(app).preferredColorScheme(.dark).tint(RepColor.ember).foregroundStyle(RepColor.ink)
            .alert("Something went wrong", isPresented: alertShown(inCover: true)) {} message: { Text(app.alert ?? "") }
        }
        .alert("Something went wrong", isPresented: alertShown(inCover: false)) {} message: { Text(app.alert ?? "") }
        .task(id: phase) { if phase == .active { await app.refresh() } }
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged).receive(on: RunLoop.main)) { _ in Task { await app.refresh() } }
    }

    private func alertShown(inCover: Bool) -> Binding<Bool> {
        Binding { app.alert != nil && (app.cover != nil) == inCover } set: { if !$0 { app.alert = nil } }
    }
}

private struct MainTabs: View {
    var body: some View {
        TabView {
            NavigationStack { TodayView() }.tabItem { Label("Train", systemImage: "dumbbell.fill") }
            NavigationStack { EatView() }.tabItem { Label("Eat", systemImage: "fork.knife") }
            NavigationStack { ProgressTab() }.tabItem { Label("Progress", systemImage: "chart.line.uptrend.xyaxis") }
            NavigationStack { PlanView() }.tabItem { Label("Plan", systemImage: "calendar") }
        }
    }
}
