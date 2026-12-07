import Foundation
import SwiftUI

/// Texte traduit (Localizable.xcstrings, généré par tools/strings_ios.py depuis les textes Android).
func tr(_ key: String, _ args: CVarArg...) -> String {
    let format = NSLocalizedString(key, comment: "")
    return args.isEmpty ? format : String(format: format, locale: Locale.current, arguments: args)
}

/// Texte au pluriel (variations « one » / « other »).
func trp(_ key: String, _ n: Int) -> String {
    String.localizedStringWithFormat(NSLocalizedString(key, comment: ""), n)
}

/// Couleurs de l'appli Android (ui-common/Theme.kt) : ambre sur fond nuit, sarcelle en touche secondaire.
enum Palette {
    static let amber = Color(red: 1.0, green: 0xB8 / 255, blue: 0x6B / 255)
    static let teal = Color(red: 0x7D / 255, green: 0xD3 / 255, blue: 0xC8 / 255)
    static let background = Color(red: 0x0F / 255, green: 0x11 / 255, blue: 0x15 / 255)
    static let surface = Color(red: 0x1A / 255, green: 0x1D / 255, blue: 0x23 / 255)
    static let surfaceHigh = Color(red: 0x22 / 255, green: 0x26 / 255, blue: 0x2D / 255)
    static let onSurface = Color(red: 0xEC / 255, green: 0xE7 / 255, blue: 0xE1 / 255)
    static let muted = Color(red: 0xBD / 255, green: 0xB6 / 255, blue: 0xAD / 255)
    static let error = Color(red: 1.0, green: 0xB4 / 255, blue: 0xAB / 255)
}
