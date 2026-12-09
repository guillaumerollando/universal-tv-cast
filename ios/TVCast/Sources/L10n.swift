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
