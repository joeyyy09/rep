import RepCore
import SwiftUI

struct RestView: View {
    @Environment(AppModel.self) private var app
    var rest: RestState
    var collapse: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 16) {
                Button(action: collapse) { Image(systemName: "chevron.down").frame(width: 48, height: 48).background(RepColor.surface2, in: .circle) }.buttonStyle(.plain).accessibilityLabel("Back to sets")
                Text(rest.title).repFont(.body).foregroundStyle(RepColor.muted)
                Spacer(minLength: 0)
            }
            ScrollView {
                VStack(spacing: 20) {
                    Text("Rest").repFont(.heading).foregroundStyle(RepColor.muted)
                    TimelineView(.periodic(from: .now, by: 0.25)) { t in
                        let left = rest.leftSec(t.date)
                        ZStack {
                            Ring(progress: Double(left) / Double(max(1, rest.totalSec)))
                            VStack(spacing: 0) {
                                Text(mmss(left)).repFont(.bigNumber).monospacedDigit()
                                Text("of \(mmss(rest.totalSec))").repFont(.body).foregroundStyle(RepColor.muted)
                            }
                            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                        }
                        .frame(width: 260, height: 260)
                        .accessibilityElement(children: .ignore).accessibilityLabel("Rest, \(left / 60) minutes \(left % 60) seconds left").accessibilityAddTraits(.updatesFrequently)
                    }
                    HStack(spacing: 12) {
                        OutlineButton("−15 s") { app.rest.adjust(-15) }.accessibilityLabel("15 seconds less")
                        OutlineButton("+15 s") { app.rest.adjust(15) }.accessibilityLabel("15 seconds more")
                    }
                    .frame(maxWidth: 220)
                }
                .frame(maxWidth: .infinity).padding(.vertical, 24)
            }
            .scrollBounceBehavior(.basedOnSize).defaultScrollAnchor(.center)
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Next up · \(rest.next)").repFont(.small).foregroundStyle(RepColor.muted)
                    Text(rest.nextDetail).repFont(.title)
                }
                Spacer()
                if !rest.setup.isEmpty { Text(rest.setup).repFont(.body).foregroundStyle(RepColor.muted).multilineTextAlignment(.trailing) }
            }
            .padding(16).card().padding(.bottom, 12)
            PrimaryButton("Skip rest, start \(rest.next)") { app.rest.skip() }
            Text(app.permissions.liveActivities ? "Also on your lock screen." : "Turn on Live Activities in Settings to see this on your lock screen.").repFont(.small).foregroundStyle(RepColor.muted).padding(.top, 8)
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background { RadialGradient(colors: [Color(hex: 0x2A1810), RepColor.ground], center: .center, startRadius: 0, endRadius: 340).background(RepColor.ground).ignoresSafeArea() }
    }
}

/// The rest timer, folded away while looking at the sets.
struct RestPill: View {
    var rest: RestState
    var open: () -> Void
    var body: some View {
        Button(action: open) {
            TimelineView(.periodic(from: .now, by: 0.25)) { t in
                HStack(spacing: 8) {
                    Text("Rest \(mmss(rest.leftSec(t.date)))").repFont(.heading).monospacedDigit().foregroundStyle(RepColor.ember)
                    Text("next \(rest.next)").repFont(.body).foregroundStyle(RepColor.ink2)
                }
                .padding(.horizontal, 20).frame(minHeight: 48).background(RepColor.surface3, in: .capsule)
            }
        }
        .buttonStyle(.plain).padding(.vertical, 6).accessibilityHint("Opens the rest timer")
    }
}
