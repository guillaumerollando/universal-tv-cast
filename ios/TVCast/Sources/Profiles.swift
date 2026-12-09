import Foundation
import SwiftUI

/// Les profils de la famille (`data/Profiles.kt`) : chacun son « Reprendre » et ses « vu ». Un profil enfant ne montre
/// que ce qui est de son âge (âge conseillé de TMDB ; inconnu : caché, sauf s'il l'a permis).
/// Discret : sans profil ajouté, rien ne change (le profil de départ, sans nom, garde les données d'avant).
@MainActor
final class Profiles: ObservableObject {
    static let shared = Profiles()

    struct Profile: Codable, Hashable, Identifiable {
        var id: String
        var name: String
        /// Profil enfant : âge conseillé maximal (6, 10, 12, 16) ; nil : adulte.
        var maxAge: Int?
        var color: UInt32 = 0xFFB74D
        var gone = false
        /// Profil enfant : montrer aussi ce dont l'âge est inconnu (vidéos perso, fichiers non reconnus).
        var showUnknown = false
        var kid: Bool { maxAge != nil }
    }

    /// Le profil de départ : ses données gardent les clés d'avant les profils.
    static let main = ""
    /// Âges proposés pour un profil enfant.
    static let ages = [6, 10, 12, 16]

    private let d = UserDefaults.standard
    /// Profils ajoutés (le profil de départ n'y est pas) ; vide : pas de profils.
    @Published private(set) var all: [Profile] = []
    @Published private(set) var current: String = Profiles.main
    private var listeners: [() -> Void] = []

    init() {
        all = raw().filter { !$0.gone }
        let c = d.string(forKey: "profile_current") ?? Self.main
        current = c == Self.main || all.contains { $0.id == c } ? c : Self.main
    }

    /// Appelé au changement de profil (historique, « vu »…) pour relire ses données.
    func onSwitch(_ f: @escaping () -> Void) { listeners.append(f) }

    /// Le profil choisi (nil : celui de départ).
    func profile() -> Profile? { all.first { $0.id == current } }
    var kid: Bool { profile()?.kid == true }
    var maxAge: Int? { profile()?.maxAge }

    /// Clé d'une donnée propre au profil choisi (« history » → « history:k3f… »).
    func key(_ base: String) -> String { current == Self.main ? base : "\(base):\(current)" }

    /// Même chose, lisible hors du fil principal.
    nonisolated static func keyNow(_ base: String) -> String {
        let c = UserDefaults.standard.string(forKey: "profile_current") ?? ""
        return c.isEmpty ? base : "\(base):\(c)"
    }

    /// Ce qui peut être montré : tout pour un adulte ; pour un enfant, l'âge connu et pas au-dessus, et l'inconnu
    /// seulement s'il l'a permis.
    func allows(_ age: Int?) -> Bool {
        guard let p = profile(), let m = p.maxAge else { return true }
        guard let age, age >= 0 else { return p.showUnknown }
        return age <= m
    }

    func switchTo(_ id: String) {
        guard id != current, id == Self.main || all.contains(where: { $0.id == id }) else { return }
        current = id
        d.set(id, forKey: "profile_current")
        listeners.forEach { $0() }
    }

    @discardableResult
    func add(name: String, maxAge: Int?, showUnknown: Bool = false) -> Profile {
        let colors: [UInt32] = [0x4FC3F7, 0x81C784, 0xF06292, 0xBA68C8, 0xFFD54F, 0x4DB6AC]
        let p = Profile(id: String(UUID().uuidString.lowercased().prefix(8)), name: String(name.trimmingCharacters(in: .whitespaces).prefix(30)),
                        maxAge: maxAge, color: colors[all.count % colors.count], showUnknown: showUnknown && maxAge != nil)
        save(raw() + [p])
        return p
    }

    func edit(_ id: String, name: String, maxAge: Int?, showUnknown: Bool = false) {
        save(raw().map { p in
            guard p.id == id else { return p }
            var x = p
            x.name = String(name.trimmingCharacters(in: .whitespaces).prefix(30))
            x.maxAge = maxAge
            x.showUnknown = showUnknown && maxAge != nil
            return x
        })
    }

    /// Supprime un profil (ses « vu » et son historique partent avec lui).
    func remove(_ id: String) {
        if current == id { switchTo(Self.main) }
        save(raw().map { p in var x = p; if x.id == id { x.gone = true }; return x })
        for base in ["lan_watched", "history"] { d.removeObject(forKey: "\(base):\(id)") }
    }

    private func raw() -> [Profile] {
        d.data(forKey: "profiles").flatMap { try? JSONDecoder().decode([Profile].self, from: $0) } ?? []
    }

    private func save(_ list: [Profile]) {
        if let data = try? JSONEncoder().encode(list) { d.set(data, forKey: "profiles") }
        all = list.filter { !$0.gone }
    }

    /// Âge conseillé d'une classification, quel que soit le pays : « 12 », « -12 », « FSK 16 », « PG-13 », « TV-14 »,
    /// « TP », « U », « G » (0), « PG » (7), « R », « TV-MA » (17)… nil : inconnu.
    nonisolated static func ageOf(_ cert: String?) -> Int? {
        guard let c = cert?.trimmingCharacters(in: .whitespaces).uppercased(), !c.isEmpty else { return nil }
        if ["NR", "NOT RATED", "UNRATED", "E", "EXEMPT"].contains(c) { return nil }
        if ["TP", "U", "G", "TV-G", "TV-Y", "AL", "T", "L", "ATP", "TOUS PUBLICS", "A", "ALL", "BTL", "S", "K-3"].contains(c) { return 0 }
        if ["PG", "TV-PG", "TV-Y7", "TV-Y7-FV", "UC", "M"].contains(c) { return 7 }
        if ["R", "TV-MA", "NC-17", "MA15+"].contains(c) { return 17 }
        if ["X", "XXX", "R18+", "R21"].contains(c) { return 18 }
        guard let m = LanRx("(\\d{1,2})").first(c), let n = Int(LanRx.group(m, 1, in: c) ?? ""), (0...21).contains(n) else { return nil }
        return n
    }
}
