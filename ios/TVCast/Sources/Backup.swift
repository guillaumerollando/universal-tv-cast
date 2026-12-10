import SwiftUI
import UniformTypeIdentifiers

/// Sauvegarde des données de l'appli dans un seul fichier (comme Android) : historique et « Reprendre », favoris,
/// appareils du réseau et dossiers suivis, vu, listes de chaînes, personnalisation, ambiances, réglages, et les photos
/// gardées par l'appli. Sans les mots de passe du réseau (trousseau de l'iPhone) ni l'achat (Apple le revérifie).
enum Backup {
    static let format = 1
    /// Clés jamais copiées : propres à ce téléphone, ou revérifiées ailleurs.
    static let skip: Set<String> = ["pack", "last_tv", "known_tvs", "cast_hosts", "selected_tv2", "link_id", "link_tvs", "link_selected", "link_hosts"]
    /// Dossiers d'Application Support sauvegardés (photos d'ambiance, listes de chaînes…).
    static var support: URL { FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0] }

    static func export() throws -> Data {
        let all = UserDefaults.standard.persistentDomain(forName: Bundle.main.bundleIdentifier ?? "") ?? [:]
        var prefs: [String: Any] = [:]
        for (k, v) in all where !skip.contains(k) && !k.hasPrefix("Apple") && !k.hasPrefix("NS") {
            if PropertyListSerialization.propertyList(v, isValidFor: .binary) { prefs[k] = v }
        }
        var files: [String: Data] = [:]
        if let e = FileManager.default.enumerator(at: support, includingPropertiesForKeys: [.isRegularFileKey]) {
            for case let u as URL in e where (try? u.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true {
                let rel = String(u.path.dropFirst(support.path.count + 1))
                if let d = try? Data(contentsOf: u) { files[rel] = d }
            }
        }
        let root: [String: Any] = ["app": "universal-tv-cast-ios", "format": format, "date": Date().timeIntervalSince1970,
                                   "prefs": prefs, "files": files]
        return try PropertyListSerialization.data(fromPropertyList: root, format: .binary, options: 0)
    }

    /// Remplace les données par celles de la sauvegarde. Faux si le fichier n'en est pas une.
    static func restore(_ data: Data) -> Bool {
        guard let root = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any],
              root["app"] as? String == "universal-tv-cast-ios", let prefs = root["prefs"] as? [String: Any] else { return false }
        let d = UserDefaults.standard
        for k in (d.persistentDomain(forName: Bundle.main.bundleIdentifier ?? "") ?? [:]).keys where !skip.contains(k) {
            d.removeObject(forKey: k)
        }
        for (k, v) in prefs where !skip.contains(k) { d.set(v, forKey: k) }
        for (rel, content) in root["files"] as? [String: Data] ?? [:] {
            let u = support.appendingPathComponent(rel)
            try? FileManager.default.createDirectory(at: u.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? content.write(to: u)
        }
        // Chemins absolus gardés dans les réglages (photos d'ambiance) : ils changent d'un iPhone à l'autre.
        if let photos = d.stringArray(forKey: "amb_photos") {
            d.set(photos.map { p in
                guard let r = p.range(of: "/Application Support/") else { return p }
                return support.appendingPathComponent(String(p[r.upperBound...])).path
            }, forKey: "amb_photos")
        }
        return true
    }
}

/// Le fichier de sauvegarde, pour la fenêtre « Enregistrer » d'iOS.
struct BackupFile: FileDocument {
    static var readableContentTypes: [UTType] { [.data] }
    var data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}

/// Les deux rangées des réglages : « Sauvegarder mes données », « Restaurer une sauvegarde ».
struct BackupRows: View {
    @State private var exporting = false
    @State private var importing = false
    @State private var confirm: Data?
    @State private var file: BackupFile?
    @State private var message: String?

    var body: some View {
        Group {
            Button {
                if let d = try? Backup.export() { file = BackupFile(data: d); exporting = true } else { message = tr("backup_failed") }
            } label: { SettingRow(icon: "square.and.arrow.down", title: tr("backup_save"), sub: tr("backup_save_sub")) }
            .buttonStyle(.plain)
            Button { importing = true } label: {
                SettingRow(icon: "arrow.counterclockwise", title: tr("backup_restore"), sub: message ?? tr("backup_restore_sub"))
            }
            .buttonStyle(.plain)
        }
        .fileExporter(isPresented: $exporting, document: file, contentType: .data,
                      defaultFilename: "universal-tv-cast-\(Date().formatted(.iso8601.year().month().day())).tvcast") { r in
            if case .success = r { message = tr("backup_done") }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.data, .item]) { r in
            guard case .success(let u) = r else { return }
            let access = u.startAccessingSecurityScopedResource()
            defer { if access { u.stopAccessingSecurityScopedResource() } }
            confirm = try? Data(contentsOf: u)
            if confirm == nil { message = tr("backup_bad_file") }
        }
        .alert(tr("backup_restore_title"), isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } })) {
            Button(tr("action_cancel"), role: .cancel) { confirm = nil }
            Button(tr("backup_restore_go"), role: .destructive) {
                if let d = confirm { message = Backup.restore(d) ? tr("ios_backup_reopen") : tr("backup_bad_file") }
                confirm = nil
            }
        } message: { Text(tr("ios_backup_restore_body")) }
    }
}
