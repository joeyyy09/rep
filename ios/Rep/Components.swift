import RepCore
import SwiftUI

struct PrimaryButton: View {
    var text: String
    var action: () -> Void
    @Environment(\.isEnabled) private var enabled
    init(_ text: String, action: @escaping () -> Void) { self.text = text; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(text).repFont(.heading).multilineTextAlignment(.center)
                .foregroundStyle(enabled ? RepColor.ground : RepColor.muted)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .frame(maxWidth: .infinity, minHeight: 56)
                .background(enabled ? RepColor.ember : RepColor.surface3, in: .rect(cornerRadius: 16))
        }
        .buttonStyle(.plain)
    }
}

struct OutlineButton: View {
    var text: String
    var action: () -> Void
    init(_ text: String, action: @escaping () -> Void) { self.text = text; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(text).repFont(.bodyStrong).multilineTextAlignment(.center).foregroundStyle(RepColor.ink)
                .padding(.horizontal, 8).padding(.vertical, 8)
                .frame(maxWidth: .infinity, minHeight: 56)
                .overlay { RoundedRectangle(cornerRadius: 16).strokeBorder(RepColor.stroke) }
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}

/// For buttons that are only a word or an icon: the whole 48-point box responds, not just the letters.
struct RoomyButtonStyle: ButtonStyle {
    var padding: CGFloat = 0
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.padding(.horizontal, padding).frame(minWidth: 48, minHeight: 48).contentShape(.rect)
            .opacity(!enabled ? 0.4 : configuration.isPressed ? 0.6 : 1)
    }
}

extension ButtonStyle where Self == RoomyButtonStyle {
    static var roomy: RoomyButtonStyle { RoomyButtonStyle() }
    static func roomy(padding: CGFloat) -> RoomyButtonStyle { RoomyButtonStyle(padding: padding) }
}

/// A − or + button, at least 48 points.
struct StepButton: View {
    var plus: Bool, label: String, outlined = false
    var action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: plus ? "plus" : "minus").font(.body.weight(.semibold)).foregroundStyle(RepColor.ink)
                .frame(width: outlined ? 56 : 48, height: outlined ? 56 : 48)
                .overlay { if outlined { Circle().strokeBorder(RepColor.stroke) } }
                .contentShape(.circle)
        }
        .buttonStyle(.plain).accessibilityLabel(label)
    }
}

/// "− 70 kg +"
struct StepperRow: View {
    var name: String, sub = "", value: String
    var minus: () -> Void, plus: () -> Void
    var body: some View {
        SettingRow(name: name, sub: sub) {
            HStack(spacing: 0) {
                StepButton(plus: false, label: "\(name), less", action: minus)
                Text(value).repFont(.number).foregroundStyle(RepColor.ink).monospacedDigit().lineLimit(1).fixedSize()
                StepButton(plus: true, label: "\(name), more", action: plus)
            }
        }
    }
}

struct SettingRow<Trailing: View>: View {
    var name: String, sub = ""
    @ViewBuilder var trailing: Trailing
    @Environment(\.dynamicTypeSize) private var size
    var body: some View {
        let layout = size.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading)) : AnyLayout(HStackLayout(spacing: 12))
        layout {
            VStack(alignment: .leading, spacing: 2) {
                Text(name).repFont(.bodyStrong).foregroundStyle(RepColor.ink)
                if !sub.isEmpty { Text(sub).repFont(.small).foregroundStyle(RepColor.muted) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            trailing
        }
        .padding(.vertical, 6).frame(minHeight: 56)
    }
}

struct Chip: View {
    var text: String, on: Bool
    var action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text).repFont(.bodyStrong).foregroundStyle(RepColor.ink).padding(.horizontal, 12)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(on ? RepColor.emberSoft : .clear, in: .rect(cornerRadius: 16))
                .overlay { RoundedRectangle(cornerRadius: 16).strokeBorder(on ? RepColor.ember : RepColor.stroke) }
                .contentShape(.rect)
        }
        .buttonStyle(.plain).accessibilityAddTraits(on ? .isSelected : [])
    }
}

struct RoundTick: View {
    var done: Bool, color = RepColor.ember, label: String
    var toggle: () -> Void
    var body: some View {
        Button(action: toggle) {
            Image(systemName: done ? "checkmark.circle.fill" : "circle").font(.system(size: 28)).foregroundStyle(done ? color : RepColor.stroke)
                .frame(width: 48, height: 48).contentShape(.rect)
        }
        .buttonStyle(.plain).accessibilityLabel(label).accessibilityAddTraits(done ? .isSelected : [])
    }
}

struct Ring: View {
    var progress: Double, stroke: CGFloat = 12, color = RepColor.ember, track = RepColor.surface3
    var body: some View {
        ZStack {
            Circle().inset(by: stroke / 2).stroke(track, lineWidth: stroke)
            Circle().inset(by: stroke / 2).trim(from: 0, to: progress.isFinite ? min(max(progress, 0), 1) : 0)
                .stroke(color, style: StrokeStyle(lineWidth: stroke, lineCap: .round)).rotationEffect(.degrees(-90))
        }
        .accessibilityHidden(true)
    }
}

struct SectionLabel: View {
    var text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).repFont(.body).foregroundStyle(RepColor.muted).padding(.top, 16).padding(.bottom, 8)
            .frame(maxWidth: .infinity, alignment: .leading).accessibilityAddTraits(.isHeader)
    }
}

struct Rule: View { var body: some View { RepColor.line.frame(height: 1) } }

/// The bar of buttons at the bottom of a full screen.
struct BottomBar<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(spacing: 0) {
            Rule()
            HStack(spacing: 8) { content }.padding(12)
        }
        .background(RepColor.ground)
    }
}

extension View {
    func card(_ radius: CGFloat = 20, border: Color = .clear, fill: Color = RepColor.surface) -> some View {
        frame(maxWidth: .infinity, alignment: .leading)
            .background(fill, in: .rect(cornerRadius: radius))
            .overlay { RoundedRectangle(cornerRadius: radius).strokeBorder(border) }
    }

    /// The scrolling page most screens use.
    func page() -> some View {
        frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 20).padding(.bottom, 24)
    }

    func sheetStyle() -> some View {
        presentationBackground(RepColor.surface2).presentationDragIndicator(.visible).preferredColorScheme(.dark)
    }

    func jsonImporter(isPresented: Binding<Bool>, app: AppModel) -> some View {
        // Downloads and chat apps often label .json as plain data or text, so any file can be picked.
        fileImporter(isPresented: isPresented, allowedContentTypes: [.json, .text, .data]) { app.importMealPlan($0) }
    }
}

extension RepCore.Day {
    /// "Monday · 5 Jan"
    var longText: String {
        let d = at(hour: 12)
        return "\(d.formatted(.dateTime.weekday(.wide))) · \(d.formatted(.dateTime.day().month(.abbreviated)))"
    }
}
