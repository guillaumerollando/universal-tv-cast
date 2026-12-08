import SwiftUI
import TVCastKit

/// Serveurs multimédias trouvés sur le Wi-Fi (NAS, box, Plex, Jellyfin…), retenus entre deux lancements.
@MainActor
final class NetworkModel: ObservableObject {
    static let shared = NetworkModel()
    @Published var servers: [MediaServer] = []
    @Published var searching = false
    @Published var message: String?
    private let key = "media_servers"

    init() {
        if let d = UserDefaults.standard.data(forKey: key), let v = try? JSONDecoder().decode([MediaServer].self, from: d) { servers = v }
    }

    func search() {
        guard !searching else { return }
        searching = true
        message = nil
        Task {
            await MediaServers.discover(timeout: 4) { s in Task { @MainActor in self.add(s) } }
            // Serveurs retenus qui n'ont pas répondu à la recherche : on les vérifie directement.
            for s in servers {
                if let fresh = try? await MediaServers.describe(s.location) { add(fresh) }
            }
            searching = false
        }
    }

    func add(_ s: MediaServer) {
        if let i = servers.firstIndex(where: { $0.udn == s.udn }) { servers[i] = s } else { servers.append(s) }
        save()
    }

    func addByAddress(_ text: String) async {
        // « 192.168.1.40 » ou « nas:8200 »
        let parts = text.trimmingCharacters(in: .whitespaces).split(separator: ":")
        guard let host = parts.first.map(String.init), !host.isEmpty else { return }
        let port = parts.count > 1 ? Int(parts[1]) : nil
        if let s = await MediaServers.probe(host, port: port) { add(s) } else { message = tr("net_add_none") }
    }

    func forget(_ s: MediaServer) { servers.removeAll { $0.udn == s.udn }; save() }

    private func save() {
        if let d = try? JSONEncoder().encode(servers) { UserDefaults.standard.set(d, forKey: key) }
    }
}

/// Liste des serveurs du réseau.
struct NetworkView: View {
    @ObservedObject var model = NetworkModel.shared
    @State private var showAdd = false
    @State private var address = ""

    var body: some View {
        List {
            Section {
                ForEach(model.servers) { s in
                    NavigationLink {
                        FolderView(server: s, objectId: "0", title: s.name)
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "externaldrive.connected.to.line.below").foregroundStyle(Palette.teal)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(s.name).foregroundStyle(Palette.onSurface)
                                Text([tr("net_media_server"), s.model].compactMap { $0 }.joined(separator: " · "))
                                    .font(.footnote).foregroundStyle(Palette.muted)
                            }
                        }
                    }
                    .swipeActions { Button(role: .destructive) { model.forget(s) } label: { Text(tr("net_forget")) } }
                }
                if model.searching {
                    HStack(spacing: 10) { ProgressView(); Text(tr("net_searching")).foregroundStyle(Palette.muted) }
                } else if model.servers.isEmpty {
                    Text(tr("net_none")).font(.footnote).foregroundStyle(Palette.muted)
                }
            } header: { Text(tr("net_found")) }
            Section {
                Button(tr("tv_search_again")) { model.search() }.disabled(model.searching)
                Button(tr("net_add")) { showAdd = true }
                if let m = model.message { Text(m).font(.footnote).foregroundStyle(Palette.error) }
            } footer: { Text(tr("net_help_nas")) }
        }
        .navigationTitle(tr("net_found"))
        .onAppear { model.search() }
        .alert(tr("net_add"), isPresented: $showAdd) {
            TextField(tr("net_add_hint"), text: $address).keyboardType(.URL).textInputAutocapitalization(.never)
            Button(tr("action_cancel"), role: .cancel) {}
            Button(tr("action_add")) { let a = address; Task { await model.addByAddress(a) } }
        } message: { Text(tr("net_add_help")) }
    }
}

/// Un dossier d'un serveur : sous-dossiers, puis vidéos, musiques et photos.
struct FolderView: View {
    @EnvironmentObject var cast: CastController
    let server: MediaServer
    let objectId: String
    let title: String
    @State private var entries: [LanEntry]?
    @State private var failed = false
    @State private var showTvs = false

    var body: some View {
        List {
            if let entries {
                if entries.isEmpty { Text(tr("net_empty_folder")).foregroundStyle(Palette.muted) }
                ForEach(entries) { e in
                    if e.kind == .folder {
                        NavigationLink { FolderView(server: server, objectId: e.ref, title: e.name) } label: { row(e) }
                    } else {
                        Button { play(e) } label: { row(e) }
                    }
                }
            } else if failed {
                Text(tr("net_error")).foregroundStyle(Palette.error)
            } else {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showTvs) { TvPicker() }
    }

    private func load() async {
        do { entries = try await MediaServers.browse(server, objectId: objectId); failed = false }
        catch { failed = true }
    }

    private func row(_ e: LanEntry) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon(e.kind)).foregroundStyle(e.kind == .folder ? Palette.amber : Palette.teal).frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(e.name).foregroundStyle(Palette.onSurface).lineLimit(2)
                if let d = e.duration { Text(Dlna.hms(d)).font(.footnote).foregroundStyle(Palette.muted) }
            }
        }
    }

    private func icon(_ k: LanEntry.Kind) -> String {
        switch k {
        case .folder: return "folder"
        case .video: return "film"
        case .audio: return "music.note"
        case .photo: return "photo"
        }
    }

    private func play(_ e: LanEntry) {
        if cast.selected == nil { showTvs = true; return }
        cast.cast(url: e.ref, title: e.name, image: e.thumb)
    }
}

/// Tuile « Réseau » de l'accueil.
struct NetworkButton: View {
    var body: some View {
        NavigationLink { NetworkView() } label: {
            HStack(spacing: 12) {
                Image(systemName: "externaldrive.connected.to.line.below").font(.title2).foregroundStyle(Palette.teal)
                Text(tr("net_found")).font(.headline).foregroundStyle(Palette.onSurface)
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Palette.muted)
            }
            .padding(16)
            .background(Palette.surface, in: RoundedRectangle(cornerRadius: 18))
        }
        .buttonStyle(.plain)
    }
}
