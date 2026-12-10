import Foundation

/// Côté téléphone du protocole de `PhoneLink.kt` : liaison par code, puis messages chiffrés (une connexion par
/// message, comme Android). Ne sait rien de la découverte ni de l'endroit où l'on garde les clés : voir l'appli.
public enum LinkClient {
    public enum PairOutcome: Equatable {
        /// Reliée : la clé à garder, et le nom que la télé se donne.
        case ok(key: Data, tvName: String)
        case wrongCode
        /// La télé n'attend pas de liaison (écran « Relier mon téléphone » fermé, ou trop d'essais).
        case closed
    }

    public enum LinkError: Error, Equatable {
        /// La télé ne nous connaît plus (elle nous a oubliés) : il faut la relier de nouveau.
        case unknownPhone
        case refused
    }

    /// Où en est la télé (réponse à « status »), comme `RemoteStatus` d'Android.
    public struct Status: Equatable {
        /// Faux quand elle ne lit plus rien (vidéo finie, arrêtée à la télécommande).
        public var active: Bool
        public var playing: Bool
        public var position: Double
        public var duration: Double
        public var live: Bool
        public init(active: Bool, playing: Bool, position: Double, duration: Double, live: Bool) {
            self.active = active; self.playing = playing; self.position = position; self.duration = duration; self.live = live
        }
    }

    /// Liaison (`PhoneLink.pair`) : « hello » avec notre clé publique, la télé répond la sienne, on envoie la preuve
    /// du code, elle répond (chiffré) ok ou non.
    public static func pair(over ch: LinkChannel, phoneId: String, phoneName: String, code: String) async throws -> PairOutcome {
        let mine = LinkWire.keyPair()
        try await ch.writeFrame(["t": "hello", "id": phoneId, "name": phoneName, "pub": LinkWire.b64(LinkWire.publicDer(mine))])
        let r = try await ch.readFrame()
        guard let pubS = r["pub"] as? String, let pub = LinkWire.unb64(pubS) else { throw LinkWire.WireError.badKey }
        let key = try LinkWire.shared(mine, theirs: pub)
        try await ch.writeFrame(["proof": LinkWire.proof(key: key, code: code)])
        let res = try LinkWire.open(key: key, try await ch.readFrame())
        if LinkWire.bool(res["ok"]) {
            return .ok(key: key, tvName: LinkWire.string(res["name"]) ?? LinkWire.string(r["name"]) ?? "")
        }
        return LinkWire.string(res["why"]) == "closed" ? .closed : .wrongCode
    }

    /// Un message chiffré à une télé reliée, et sa réponse en clair (`PhoneLink.request`).
    public static func request(over ch: LinkChannel, key: Data, phoneId: String, _ msg: [String: Any]) async throws -> [String: Any] {
        var out = try LinkWire.seal(key: key, msg)
        out["t"] = "msg"
        out["id"] = phoneId
        try await ch.writeFrame(out)
        let r = try await ch.readFrame()
        // Télé qui ne nous connaît pas : réponse en clair {"ok": false, "why": "unknown"}.
        if r["iv"] == nil {
            if LinkWire.string(r["why"]) == "unknown" { throw LinkError.unknownPhone }
            throw LinkError.refused
        }
        return try LinkWire.open(key: key, r)
    }

    // MARK: - Les messages (mêmes noms que TvLink.message)

    public static func playMessage(_ m: LinkMedia) -> [String: Any] { ["t": "play", "media": m.json()] }
    public static func statusMessage() -> [String: Any] { ["t": "status"] }
    /// « toggle » (pause / reprise), « seek » (vers [value] secondes) ou « stop ».
    public static func controlMessage(_ action: String, _ value: Double = 0) -> [String: Any] { ["t": "ctl", "a": action, "v": value] }

    public static func status(from o: [String: Any]) -> Status {
        Status(active: LinkWire.bool(o["active"]), playing: LinkWire.bool(o["playing"]), position: LinkWire.double(o["pos"]),
               duration: LinkWire.double(o["dur"]), live: LinkWire.bool(o["live"]))
    }
}
