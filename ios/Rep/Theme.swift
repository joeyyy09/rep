import CoreText
import SwiftUI
import UIKit

/// The colours in ui/theme/Theme.kt.
enum RepColor {
    static let ground = Color(hex: 0x0B0B0C)
    static let surface = Color(hex: 0x141416)
    static let surface2 = Color(hex: 0x1A1A1C)
    static let surface3 = Color(hex: 0x232326)
    static let line = Color(hex: 0x2A2A2D)
    static let ink = Color(hex: 0xF5F2EE)
    static let ink2 = Color(hex: 0xC9C4BE)
    static let muted = Color(hex: 0x9A958F)
    static let stroke = Color(hex: 0x6E6A66)
    static let ember = Color(hex: 0xFF6B2C)
    static let emberSoft = Color(hex: 0xFF6B2C).opacity(0.16)
    static let emberText = Color(hex: 0xFFB08A)
    static let reason = Color(hex: 0x33201A)
    static let protein = Color(hex: 0xF2B53A)
    static let pull = Color(hex: 0x5C9DFF)
    static let legs = Color(hex: 0xF2B53A)
    static let rest = Color(hex: 0x4CB07A)
    static let danger = Color(hex: 0xE5484D)
    static let dangerText = Color(hex: 0xFF9C9F)

    static func kind(_ k: String) -> Color {
        switch k { case "push": ember; case "pull": pull; case "legs": legs; default: rest }
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}

/// Space Grotesk for titles and numbers, Inter for text. Sizes follow the user's text size setting.
struct RepFont {
    var name: String, weight: Int, size: CGFloat, relativeTo: Font.TextStyle

    private static func grotesk(_ w: Int, _ s: CGFloat, _ r: Font.TextStyle) -> RepFont { .init(name: "SpaceGrotesk-Light", weight: w, size: s, relativeTo: r) }
    private static func inter(_ w: Int, _ s: CGFloat, _ r: Font.TextStyle) -> RepFont { .init(name: "Inter-Regular", weight: w, size: s, relativeTo: r) }

    static let hero = grotesk(700, 40, .largeTitle)
    static let display = grotesk(700, 32, .largeTitle)
    static let title = grotesk(700, 24, .title2)
    static let heading = grotesk(500, 18, .headline)
    static let number = grotesk(500, 20, .title3)
    static let bigNumber = grotesk(700, 56, .largeTitle)
    static let body = inter(400, 15, .body)
    static let bodyStrong = inter(600, 15, .body)
    static let small = inter(400, 13, .footnote)
    static let label = inter(600, 12, .caption)
    static let tiny = inter(400, 11, .caption2)

    /// Both files are variable fonts, so the weight is set on the 'wght' axis.
    func font(size: CGFloat) -> Font {
        let wght = 0x7767_6874
        let d = CTFontDescriptorCreateWithAttributes([kCTFontNameAttribute: name, kCTFontVariationAttribute: [wght: weight]] as CFDictionary)
        return Font(CTFontCreateWithFontDescriptor(d, size, nil))
    }
}

private struct RepFontModifier: ViewModifier {
    let spec: RepFont
    @ScaledMetric private var size: CGFloat
    init(_ spec: RepFont) {
        self.spec = spec
        _size = ScaledMetric(wrappedValue: spec.size, relativeTo: spec.relativeTo)
    }
    func body(content: Content) -> some View { content.font(spec.font(size: size)) }
}

extension View {
    func repFont(_ f: RepFont) -> some View { modifier(RepFontModifier(f)) }
}
