import Foundation

/// Recherche des télés DLNA sur le Wi-Fi.
///
/// Sur iPhone, la diffusion SSDP (multicast) demande une autorisation spéciale d'Apple. Sans elle, la recherche marche
/// quand même : chaque adresse du réseau local est interrogée en direct (M-SEARCH en unicast, puis ports habituels des
/// récepteurs), comme la version Android le fait pour les télés qui ne répondent pas à la recherche.
public enum Discovery {
    static let targets = [
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:schemas-upnp-org:service:AVTransport:1",
    ]

    /// Cherche les télés pendant environ [timeout] secondes ; [onFound] est appelé dès qu'une télé est décrite.
    /// - known : adresses de description déjà connues (vérifiées tout de suite).
    /// - multicast : envoyer aussi la recherche classique (si l'appli a l'autorisation, ou sous Linux pour les tests).
    /// - hosts : adresses à sonder (par défaut tout le /24 du téléphone).
    public static func discover(
        known: [String] = [], timeout: TimeInterval = 5, multicast: Bool = true, hosts: [String]? = nil,
        probePorts: [Int] = Dlna.probePorts,
        onFound: @escaping @Sendable (Renderer) -> Void
    ) async {
        let state = DiscoveryState()
        let myIp = LocalNet.localIPv4()
        let sweep = hosts ?? myIp.map { ip -> [String] in
            let prefix = ip.split(separator: ".").dropLast().joined(separator: ".")
            return (1...254).map { "\(prefix).\($0)" }.filter { $0 != ip }
        } ?? []

        @Sendable func tryLocation(_ loc: String, awake: Bool) async {
            guard await state.firstLocation(loc) else { return }
            guard var r = try? await Dlna.describe(loc) else { return }
            r.awake = awake
            if await state.firstUdn(r.udn) { onFound(r) }
        }

        await withTaskGroup(of: Void.self) { group in
            for loc in known { group.addTask { await tryLocation(loc, awake: false) } }

            // 1. M-SEARCH (multicast si permis, et unicast vers chaque adresse) ; les réponses donnent LOCATION.
            group.addTask {
                let replies = await Task.detached { () -> [(String, String)] in
                    ssdpSearch(hosts: sweep, multicast: multicast, timeout: min(timeout, 4))
                }.value
                await withTaskGroup(of: Void.self) { g in
                    for (text, _) in replies where Dlna.isRendererMessage(text) {
                        if let loc = Upnp.location(text) { g.addTask { await tryLocation(loc, awake: true) } }
                    }
                }
            }

            // 2. Sondage des ports habituels : les télés qui ignorent toute recherche (Philips Titan OS).
            group.addTask {
                await withTaskGroup(of: Void.self) { g in
                    var running = 0
                    for host in sweep {
                        for port in probePorts {
                            if running >= 64 { await g.next(); running -= 1 }
                            running += 1
                            g.addTask {
                                let open = await Task.detached { LocalNet.portOpen(host, port, timeoutMs: 300) }.value
                                guard open else { return }
                                for path in Dlna.descPaths {
                                    let loc = "http://\(host):\(port)\(path)"
                                    guard await state.firstLocation(loc) else { continue }
                                    if var r = try? await Dlna.describe(loc) {
                                        r.awake = false
                                        if await state.firstUdn(r.udn) { onFound(r) }
                                        break
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /// Envoie les M-SEARCH (3 tours) et rassemble les réponses pendant [timeout] secondes. Bloquant.
    static func ssdpSearch(hosts: [String], multicast: Bool, timeout: TimeInterval, targets: [String] = Discovery.targets) -> [(String, String)] {
        guard let sock = UdpSocket(bindIp: nil, port: 0) else { return [] }
        var replies: [(String, String)] = []
        let start = Date()
        var rounds = 0
        while Date().timeIntervalSince(start) < timeout {
            if rounds < 3 && Date().timeIntervalSince(start) >= Double(rounds) * 1.2 {
                for st in targets {
                    // Sans l'autorisation multicast d'Apple, cet envoi échoue simplement.
                    if multicast { sock.send(Upnp.mSearch(st), to: Upnp.ssdpAddr, port: 1900) }
                    // L'unicast n'est envoyé qu'une fois : 254 adresses × 2 cibles.
                    if rounds == 0 { for h in hosts { sock.send(Upnp.mSearch(st, host: h), to: h, port: 1900) } }
                }
                rounds += 1
            }
            if let r = sock.receive(timeoutMs: 200) { replies.append(r) }
        }
        return replies
    }
}

actor DiscoveryState {
    private var locations = Set<String>()
    private var udns = Set<String>()
    func firstLocation(_ l: String) -> Bool { locations.insert(l).inserted }
    func firstUdn(_ u: String) -> Bool { udns.insert(u).inserted }
}
