import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

@main
struct RepWidgets: WidgetBundle {
    var body: some Widget { RestLiveActivity() }
}

private let ember = Color(red: 1, green: 0x6B / 255, blue: 0x2C / 255)
private let ground = Color(red: 0x0B / 255, green: 0x0B / 255, blue: 0x0C / 255)

/// The rest countdown on the lock screen and in the Dynamic Island. The system counts down by itself; when the
/// rest ends the content goes stale and the "Go" version is drawn.
struct RestLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: RestActivityAttributes.self) { context in
            LockScreen(state: context.state, over: context.isStale)
                .activityBackgroundTint(ground)
                .activitySystemActionForegroundColor(ember)
        } dynamicIsland: { context in
            let over = context.isStale
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Label(over ? "Go" : "Rest", systemImage: "dumbbell.fill").foregroundStyle(ember).font(.headline)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    if !over { Countdown(state: context.state).font(.title2.bold()).frame(width: 72) }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 8) {
                        Next(state: context.state).frame(maxWidth: .infinity, alignment: .leading)
                        if !over { Buttons() }
                    }
                }
            } compactLeading: {
                Image(systemName: "dumbbell.fill").foregroundStyle(ember).accessibilityLabel("Rest")
            } compactTrailing: {
                if over { Text("Go").foregroundStyle(ember).bold() } else { Countdown(state: context.state).frame(width: 44) }
            } minimal: {
                if over { Text("Go").foregroundStyle(ember).bold() } else { Countdown(state: context.state).font(.caption2) }
            }
            .keylineTint(ember)
        }
    }
}

private struct LockScreen: View {
    var state: RestActivityAttributes.ContentState
    var over: Bool
    var body: some View {
        VStack(spacing: 12) {
            HStack(alignment: .firstTextBaseline) {
                if over { Text("Go").font(.title.bold()).foregroundStyle(ember) }
                Next(state: state)
                Spacer()
                if !over { Countdown(state: state).font(.largeTitle.bold()).frame(maxWidth: 110) }
            }
            if !over {
                ProgressView(timerInterval: state.startedAt...max(state.startedAt, state.endsAt), countsDown: true, label: { EmptyView() }, currentValueLabel: { EmptyView() })
                    .tint(ember)
                Buttons()
            }
        }
        .foregroundStyle(.white)
        .padding(16)
    }
}

private struct Next: View {
    var state: RestActivityAttributes.ContentState
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("Next: \(state.next)").font(.headline)
            Text(state.detail).font(.subheadline).foregroundStyle(.secondary)
        }
        .lineLimit(1)
    }
}

private struct Countdown: View {
    var state: RestActivityAttributes.ContentState
    var body: some View {
        Text(timerInterval: state.startedAt...max(state.startedAt, state.endsAt), countsDown: true)
            .monospacedDigit().multilineTextAlignment(.trailing).foregroundStyle(ember)
    }
}

private struct Buttons: View {
    var body: some View {
        HStack(spacing: 12) {
            Button(intent: AddRestIntent()) { Text("+15 s").frame(maxWidth: .infinity) }
            Button(intent: SkipRestIntent()) { Text("Skip").frame(maxWidth: .infinity) }
        }
        .buttonStyle(.bordered).tint(ember).font(.headline)
    }
}
