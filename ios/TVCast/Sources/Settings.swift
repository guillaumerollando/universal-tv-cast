import SwiftUI
import StoreKit
import UIKit

/// Liens propres à la version iPhone.
enum AppLinks {
    /// Identifiant App Store de l'appli : connu une fois la fiche créée sur App Store Connect (à renseigner alors).
    static let appStoreId = ""
    static var storePage: String {
        appStoreId.isEmpty ? "https://rollandostudio.com" : "https://apps.apple.com/app/id\(appStoreId)"
    }
    static let support = "support@rollandostudio.com"
    static let studio = "https://rollandostudio.com"
    static var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0" }
}

/// Réglages : les 4 incontournables du studio (standard-incontournables.md), dans l'ordre
/// Partager → Noter → Signaler un problème → signature Rollando Studio.
struct SettingsView: View {
    @EnvironmentObject var cast: CastController
    @Environment(\.requestReview) private var requestReview
    @Environment(\.openURL) private var openURL
    @State private var copied = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ShareLink(item: tr("share_text", AppLinks.storePage)) {
                        row("square.and.arrow.up", tr("settings_share"), tr("settings_share_sub"))
                    }
                    Button {
                        if AppLinks.appStoreId.isEmpty { requestReview() }
                        else if let u = URL(string: "https://apps.apple.com/app/id\(AppLinks.appStoreId)?action=write-review") { openURL(u) }
                    } label: { row("star", tr("settings_rate"), tr("settings_rate_sub")) }
                    Button { report() } label: { row("ladybug", tr("help_report"), nil) }
                    if copied {
                        Text(tr("report_no_mail", AppLinks.support)).font(.footnote).foregroundStyle(Palette.muted)
                    }
                }
                Section {
                    VStack(spacing: 10) {
                        Text(tr("about_body")).font(.footnote).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                        Text("\(tr("app_name")) · \(tr("about_version", AppLinks.version))").font(.footnote).foregroundStyle(Palette.muted)
                        Text(tr("about_made_by")).font(.caption).foregroundStyle(Palette.muted)
                        Image("RollandoStudio").resizable().scaledToFit().frame(height: 40)
                            .accessibilityLabel("Rollando Studio")
                        Button(tr("about_more")) { if let u = URL(string: AppLinks.studio) { openURL(u) } }
                            .font(.callout)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                }
                .listRowBackground(Color.clear)
            }
            .navigationTitle(tr("settings_title"))
            .scrollContentBackground(.hidden)
            .background(Palette.background.ignoresSafeArea())
        }
    }

    private func row(_ icon: String, _ title: String, _ sub: String?) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon).foregroundStyle(Palette.amber).frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).foregroundStyle(Palette.onSurface)
                if let sub { Text(sub).font(.footnote).foregroundStyle(Palette.muted) }
            }
        }
    }

    /// Mail prérempli vers le support : version, système, modèle, langue, télé choisie, dernière erreur.
    private func report() {
        let d = UIDevice.current
        var model = "iPhone"
        var sys = utsname()
        uname(&sys)
        model = withUnsafeBytes(of: &sys.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
        let info = [
            "Universal TV Cast \(AppLinks.version) (iOS)",
            "\(d.systemName) \(d.systemVersion) · \(model)",
            "Langue : \(Locale.current.identifier)",
            cast.selected.map { "Télé : \($0.name) (\($0.kind.rawValue)\($0.manufacturer.map { ", " + $0 } ?? ""))" },
            cast.error.map { "Dernière erreur : \($0)" },
        ].compactMap { $0 }.joined(separator: "\n")
        let body = "\(tr("report_intro"))\n\n\n\n————————\n\(info)"
        var c = URLComponents()
        c.scheme = "mailto"
        c.path = AppLinks.support
        c.queryItems = [URLQueryItem(name: "subject", value: "[Bug] Universal TV Cast \(AppLinks.version) iOS"),
                        URLQueryItem(name: "body", value: body)]
        guard let u = c.url else { return }
        UIApplication.shared.open(u) { ok in
            if !ok {
                UIPasteboard.general.string = AppLinks.support
                copied = true
            }
        }
    }
}
