import Foundation
import Crypto

/// « Relier une télé » : ce que le téléphone et l'appli de la télé (Android TV / Google TV) s'échangent sur le Wi-Fi,
/// sans serveur ni compte. Identique octet pour octet à `core/.../link/Wire.kt` d'Android :
///  - trames : 4 octets de longueur (gros-boutiste), puis un objet JSON (UTF-8) ;
///  - liaison : chacun envoie sa clé publique ECDH P-256 (forme X.509 « SubjectPublicKeyInfo », en base64), la clé
///    commune en est tirée (HKDF-SHA256 : sel de 32 zéros, info « tvcast-link-v1 », 32 octets), et le téléphone prouve
///    qu'il a vu le code de la télé (HMAC-SHA256 de « pair:<code> » avec la clé commune, en base64) ;
///  - ensuite chaque message est chiffré (AES-256-GCM, nonce de 12 octets, étiquette de 16 octets collée au bout
///    du chiffré comme le fait Java) : `{"iv": base64, "ct": base64}`.
public enum LinkWire {
    /// Service Bonjour / NSD annoncé par l'appli de la télé (« _tvcastlink._tcp. » côté Android).
    public static let service = "_tvcastlink._tcp"
    /// Trame la plus longue acceptée (comme Android : 8 Mo).
    public static let maxFrame = 8 * 1024 * 1024

    public enum WireError: Error, Equatable {
        case frameTooLong(Int)
        case badJson
        case badKey
        case badSealed
        case closed
        case timeout
        case unreachable(String)
    }

    // MARK: - Trames

    /// 4 octets de longueur puis le JSON.
    public static func frame(_ o: [String: Any]) throws -> Data {
        let body = try json(o)
        var n = UInt32(body.count).bigEndian
        var out = Data(bytes: &n, count: 4)
        out.append(body)
        return out
    }

    /// Longueur annoncée par l'en-tête de 4 octets (vérifiée comme Android : 1 à 8 Mo).
    public static func frameLength(_ header: Data) throws -> Int {
        guard header.count == 4 else { throw WireError.closed }
        let b = [UInt8](header)
        let n = Int(b[0]) << 24 | Int(b[1]) << 16 | Int(b[2]) << 8 | Int(b[3])
        guard (1...maxFrame).contains(n) else { throw WireError.frameTooLong(n) }
        return n
    }

    public static func json(_ o: [String: Any]) throws -> Data {
        guard JSONSerialization.isValidJSONObject(o) else { throw WireError.badJson }
        return try JSONSerialization.data(withJSONObject: o)
    }

    public static func parse(_ d: Data) throws -> [String: Any] {
        guard let o = try? JSONSerialization.jsonObject(with: d), let dict = o as? [String: Any] else { throw WireError.badJson }
        return dict
    }

    // MARK: - Base64 (Android : Base64.NO_WRAP = base64 standard, avec « = », sans retour à la ligne)

    public static func b64(_ d: Data) -> String { d.base64EncodedString() }
    public static func unb64(_ s: String) -> Data? { Data(base64Encoded: s) }

    // MARK: - Clés

    public typealias KeyPair = P256.KeyAgreement.PrivateKey

    public static func keyPair() -> KeyPair { P256.KeyAgreement.PrivateKey() }

    /// Clé publique telle que Java l'envoie (`PublicKey.encoded` : X.509 SubjectPublicKeyInfo, point non compressé).
    public static func publicDer(_ k: KeyPair) -> Data { k.publicKey.derRepresentation }

    /// Clé commune (32 octets) tirée de notre paire et de la clé publique de l'autre (`Wire.shared`).
    public static func shared(_ mine: KeyPair, theirs: Data) throws -> Data {
        guard let pub = try? P256.KeyAgreement.PublicKey(derRepresentation: theirs) else { throw WireError.badKey }
        let secret = try mine.sharedSecretFromKeyAgreement(with: pub)
        // Java (KeyAgreement « ECDH ») rend l'abscisse du point commun, 32 octets : la même chose ici.
        let ikm = secret.withUnsafeBytes { Data($0) }
        return hkdf(ikm, info: Data("tvcast-link-v1".utf8))
    }

    static func hmac(_ key: Data, _ data: Data) -> Data {
        Data(HMAC<SHA256>.authenticationCode(for: data, using: SymmetricKey(data: key)))
    }

    /// HKDF-SHA256 à un seul bloc, exactement comme `Wire.hkdf` : PRK = HMAC(zéros, ikm) ; OKM = HMAC(PRK, info || 0x01).
    static func hkdf(_ ikm: Data, info: Data) -> Data {
        let prk = hmac(Data(count: 32), ikm)
        return hmac(prk, info + Data([1]))
    }

    /// Preuve qu'on a vu le code de la télé (`Wire.proof`).
    public static func proof(key: Data, code: String) -> String { b64(hmac(key, Data("pair:\(code)".utf8))) }

    // MARK: - Messages chiffrés

    /// `{"iv": …, "ct": …}` : le JSON chiffré et authentifié (`Wire.seal`).
    public static func seal(key: Data, _ o: [String: Any]) throws -> [String: Any] {
        let plain = try json(o)
        let nonce = AES.GCM.Nonce()
        let box = try AES.GCM.seal(plain, using: SymmetricKey(data: key), nonce: nonce)
        return ["iv": b64(Data(nonce)), "ct": b64(box.ciphertext + box.tag)]
    }

    /// Le JSON en clair d'un message chiffré (`Wire.open`) ; erreur si la clé n'est pas la bonne.
    public static func open(key: Data, _ o: [String: Any]) throws -> [String: Any] {
        guard let ivS = o["iv"] as? String, let ctS = o["ct"] as? String,
              let iv = unb64(ivS), let ct = unb64(ctS), ct.count >= 16 else { throw WireError.badSealed }
        do {
            let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: iv), ciphertext: ct.prefix(ct.count - 16), tag: ct.suffix(16))
            return try parse(try AES.GCM.open(box, using: SymmetricKey(data: key)))
        } catch let e as WireError {
            throw e
        } catch {
            throw WireError.badSealed
        }
    }

    /// Identifiant au hasard (9 octets en base64 « sûr pour les adresses », comme `Wire.randomId`).
    public static func randomId() -> String {
        var g = SystemRandomNumberGenerator()
        let bytes = Data((0..<9).map { _ in UInt8.random(in: 0...255, using: &g) })
        return b64(bytes).replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "+", with: "-")
    }

    // MARK: - Lecture tolérante des valeurs JSON (iPhone et Linux ne rendent pas les nombres pareil)

    public static func bool(_ v: Any?) -> Bool {
        if let b = v as? Bool { return b }
        if let n = v as? NSNumber { return n.boolValue }
        return false
    }

    public static func double(_ v: Any?, _ def: Double = 0) -> Double {
        if let d = v as? Double { return d }
        if let i = v as? Int { return Double(i) }
        if let n = v as? NSNumber { return n.doubleValue }
        if let s = v as? String, let d = Double(s) { return d }
        return def
    }

    public static func int(_ v: Any?) -> Int? {
        if let i = v as? Int { return i }
        if let d = v as? Double { return Int(d) }
        if let n = v as? NSNumber { return n.intValue }
        return nil
    }

    public static func string(_ v: Any?) -> String? { v is NSNull ? nil : v as? String }
}
