import AVFoundation
import CoreMedia
import ImprovedTVCore
import SwiftUI

/// Réglages des sous-titres (taille, couleur des lettres, fond) traduits pour les deux lecteurs.
enum SubtitleStyling {
    /// Lecteur d'Apple : règles de style des sous-titres texte (WebVTT, etc.). Les sous-titres en image gardent les leurs.
    static func rules(_ style: SubtitleStyle) -> [AVTextStyleRule] {
        var attributes: [String: Any] = [
            kCMTextMarkupAttribute_ForegroundColorARGB as String: components(style.colorArgb),
            kCMTextMarkupAttribute_RelativeFontSize as String: NSNumber(value: style.relativeSizePercent),
        ]
        if style.hasBackground {
            attributes[kCMTextMarkupAttribute_BackgroundColorARGB as String] = components(style.backgroundArgb)
        } else {
            attributes[kCMTextMarkupAttribute_BackgroundColorARGB as String] = [0, 0, 0, 0].map { NSNumber(value: $0) }
            attributes[kCMTextMarkupAttribute_CharacterEdgeStyle as String] = kCMTextMarkupCharacterEdgeStyle_Uniform
        }
        return AVTextStyleRule(textMarkupAttributes: attributes).map { [$0] } ?? []
    }

    /// Second lecteur (mpv) : options équivalentes.
    static func mpvOptions(_ style: SubtitleStyle) -> [(String, String)] {
        var options = [
            ("sub-scale", String(format: "%.2f", Double(style.relativeSizePercent) / 100)),
            ("sub-color", hex(style.colorArgb)),
        ]
        if style.hasBackground {
            options += [("sub-border-style", "opaque-box"), ("sub-back-color", hex(style.backgroundArgb)), ("sub-outline-color", hex(style.backgroundArgb))]
        } else {
            options += [("sub-border-style", "outline-and-shadow"), ("sub-outline-color", "#FF000000"), ("sub-outline-size", "2.5")]
        }
        return options
    }

    /// Couleur SwiftUI (aperçu dans les réglages).
    static func color(_ argb: Int64) -> Color {
        let c = components(argb).map { $0.doubleValue }
        return Color(.sRGB, red: c[1], green: c[2], blue: c[3], opacity: c[0])
    }

    /// A, R, G, B entre 0 et 1.
    static func components(_ argb: Int64) -> [NSNumber] {
        [24, 16, 8, 0].map { shift in NSNumber(value: Double((argb >> shift) & 0xFF) / 255) }
    }

    /// « #AARRGGBB » pour mpv.
    static func hex(_ argb: Int64) -> String {
        String(format: "#%08X", UInt32(truncatingIfNeeded: argb))
    }
}

/// Réglages > Lecteur > Sous-titres : taille, couleur des lettres, fond, avec un aperçu.
struct SubtitleSettingsView: View {
    @EnvironmentObject private var model: AppModel
    @State private var style: SubtitleStyle?

    private static let titles = ["Taille", "Couleur des lettres", "Fond"]

    var body: some View {
        List {
            if let style {
                Section {
                    ZStack {
                        Color.gray.opacity(0.5)
                        Text("Exemple de sous-titres")
                            .font(.system(size: 38 * CGFloat(style.relativeSizePercent) / 100, weight: .medium))
                            .foregroundStyle(SubtitleStyling.color(style.colorArgb))
                            .padding(.horizontal, 12)
                            .background(style.hasBackground ? SubtitleStyling.color(style.backgroundArgb) : .clear)
                            .shadow(color: style.hasBackground ? .clear : .black, radius: 2)
                    }
                    .frame(height: 160)
                }
                ForEach(0..<3, id: \.self) { setting in
                    Section(Self.titles[setting]) {
                        let choices = model.core.subtitleChoices(setting: Int32(setting))
                        ForEach(Array(choices.enumerated()), id: \.offset) { index, label in
                            Button {
                                Task {
                                    try? await model.core.setSubtitle(setting: Int32(setting), index: Int32(index))
                                    self.style = model.core.subtitleStyle()
                                }
                            } label: {
                                HStack {
                                    Text(label)
                                    Spacer()
                                    if selected(setting, in: style) == index { Image(systemName: "checkmark") }
                                }
                            }
                        }
                    }
                }
                Section {
                    Text("S’applique aux sous-titres texte. Ceux fournis en image (certaines chaînes, fichiers MKV) gardent leur style.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle("Sous-titres")
        .onAppear { style = model.core.subtitleStyle() }
    }

    private func selected(_ setting: Int, in style: SubtitleStyle) -> Int {
        switch setting {
        case 0: return Int(style.size)
        case 1: return Int(style.color)
        default: return Int(style.background)
        }
    }
}
