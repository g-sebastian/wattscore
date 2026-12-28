import SwiftUI

extension Color {
    init(hex: UInt32) {
        self.init(red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255)
    }

    static let background = Color(hex: 0x080808)
    static let gold = Color(hex: 0xFFD700)
    static let lightGold = Color(hex: 0xFFE08A)
    static let hot = Color(hex: 0xFF6B35)
    static let danger = Color(hex: 0xFF6161)
    static let button = Color(hex: 0x1C1C1C)
    static let hint = Color(hex: 0x9A9A9A)
}

/// Feste Größe aus dem Entwurf, die mit der Schriftgröße des Systems mitwächst.
private struct ScaledFont: ViewModifier {
    @ScaledMetric private var size: CGFloat
    private let weight: Font.Weight
    private let design: Font.Design

    init(size: CGFloat, weight: Font.Weight, design: Font.Design) {
        _size = ScaledMetric(wrappedValue: size)
        self.weight = weight
        self.design = design
    }

    func body(content: Content) -> some View {
        content.font(.system(size: size, weight: weight, design: design))
    }
}

extension View {
    func font(_ size: CGFloat, _ weight: Font.Weight = .regular, _ design: Font.Design = .default) -> some View {
        modifier(ScaledFont(size: size, weight: weight, design: design))
    }

    func card(fill: Color = Color(hex: 0x111111), border: Color = Color(hex: 0x222222), width: CGFloat = 1) -> some View {
        background {
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(fill)
                .overlay {
                    RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(border, lineWidth: width)
                }
        }
    }
}

/// Flächiger Knopf, der beim Drücken kurz heller wird.
struct FlatButtonStyle: ButtonStyle {
    var color = Color.button
    var radius: CGFloat = 10

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .background(color, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .fill(.gray.opacity(configuration.isPressed ? 0.3 : 0))
            }
            .contentShape(Rectangle())
    }
}
