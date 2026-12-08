import Foundation

/// Le langage commun des appareils du réseau (UPnP) : messages SSDP, SOAP, lecture simple du XML.
/// Même comportement que `core/…/net/Upnp.kt` côté Android.
public enum Upnp {
    public static let ssdpAddr = "239.255.255.250"

    static func mSearch(_ st: String, host: String = ssdpAddr) -> Data {
        Data(("M-SEARCH * HTTP/1.1\r\nHOST: \(host):1900\r\nMAN: \"ssdp:discover\"\r\n" +
              "MX: 2\r\nST: \(st)\r\nUSER-AGENT: iOS UPnP/1.0 UniversalTVCast/1.0\r\n\r\n").utf8)
    }

    /// Valeur d'un en-tête d'un message SSDP (« LOCATION: … »).
    public static func header(_ text: String, _ name: String) -> String? {
        for line in text.split(whereSeparator: { $0.isNewline }) {
            guard let colon = line.firstIndex(of: ":") else { continue }
            if line[..<colon].trimmingCharacters(in: .whitespaces).caseInsensitiveCompare(name) == .orderedSame {
                return line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
            }
        }
        return nil
    }

    public static func location(_ text: String) -> String? { header(text, "LOCATION").flatMap { $0.isEmpty ? nil : $0 } }

    /// Corps d'une commande SOAP.
    public static func soapBody(type: String, action: String, args: [(String, String)]) -> Data {
        var s = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
        s += "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
        s += "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
        s += "<u:\(action) xmlns:u=\"\(type)\">"
        for (k, v) in args { s += "<\(k)>\(esc(v))</\(k)>" }
        s += "</u:\(action)></s:Body></s:Envelope>"
        return Data(s.utf8)
    }

    public static func esc(_ s: String) -> String {
        var o = ""
        o.reserveCapacity(s.count + 16)
        for c in s {
            switch c {
            case "&": o += "&amp;"
            case "<": o += "&lt;"
            case ">": o += "&gt;"
            case "\"": o += "&quot;"
            case "'": o += "&apos;"
            default: o.append(c)
            }
        }
        return o
    }

    public static func unescape(_ s: String) -> String {
        s.replacingOccurrences(of: "&lt;", with: "<").replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"").replacingOccurrences(of: "&apos;", with: "'")
            .replacingOccurrences(of: "&amp;", with: "&")
    }

    /// Contenu de la première balise [name] (préfixe d'espace de noms ignoré), tel quel.
    public static func tag(_ xml: String, _ name: String) -> String? {
        tags(xml, name).first
    }

    /// Contenu de toutes les balises [name], dans l'ordre.
    public static func tags(_ xml: String, _ name: String) -> [String] {
        var out: [String] = []
        var rest = xml[...]
        while let open = findOpen(rest, name) {
            let afterOpen = open.upperBound
            guard let close = findClose(xml[afterOpen...], name) else { break }
            out.append(String(xml[afterOpen..<close.lowerBound]).trimmingCharacters(in: .whitespacesAndNewlines))
            rest = xml[close.upperBound...]
        }
        return out
    }

    /// Éléments [name] avec leurs attributs : [(attributs, contenu)]. Les éléments vides (« <x/> ») ont un contenu vide.
    public static func elements(_ xml: String, _ name: String) -> [(attrs: [String: String], inner: String)] {
        var out: [(attrs: [String: String], inner: String)] = []
        var rest = xml[...]
        while let lt = findOpenOrEmpty(rest, name) {
            let tagText = rest[lt.range]
            let attrs = parseAttrs(tagText)
            if lt.selfClosing {
                out.append((attrs, ""))
                rest = rest[lt.range.upperBound...]
                continue
            }
            guard let close = findClose(rest[lt.range.upperBound...], name) else { break }
            out.append((attrs, String(rest[lt.range.upperBound..<close.lowerBound]).trimmingCharacters(in: .whitespacesAndNewlines)))
            rest = rest[close.upperBound...]
        }
        return out
    }

    private static func findOpenOrEmpty(_ s: Substring, _ name: String) -> (range: Range<Substring.Index>, selfClosing: Bool)? {
        var i = s.startIndex
        while let lt = s[i...].firstIndex(of: "<") {
            guard let gt = s[lt...].firstIndex(of: ">") else { return nil }
            let inner = s[s.index(after: lt)..<gt]
            if !inner.hasPrefix("/") && !inner.hasPrefix("?") && !inner.hasPrefix("!") {
                let tagName = inner.prefix { !$0.isWhitespace && $0 != "/" }
                let local = tagName.split(separator: ":").last.map(String.init) ?? ""
                if local == name { return (lt..<s.index(after: gt), inner.hasSuffix("/")) }
            }
            i = s.index(after: lt)
        }
        return nil
    }

    /// Attributs d'une balise ouvrante (préfixes d'espace de noms gardés : « dlna:profileID »).
    static func parseAttrs(_ tag: Substring) -> [String: String] {
        var out: [String: String] = [:]
        var s = tag.dropFirst().prefix { $0 != ">" }
        s = s.drop { !$0.isWhitespace }
        while let eq = s.firstIndex(of: "=") {
            let key = s[..<eq].trimmingCharacters(in: .whitespacesAndNewlines)
            var j = s.index(after: eq)
            while j < s.endIndex && s[j].isWhitespace { j = s.index(after: j) }
            guard j < s.endIndex else { break }
            let q = s[j]
            if q == "\"" || q == "'" {
                let start = s.index(after: j)
                let end = s[start...].firstIndex(of: q) ?? s.endIndex
                out[key] = unescape(String(s[start..<end]))
                s = end < s.endIndex ? s[s.index(after: end)...] : s[end...]
            } else {
                let end = s[j...].firstIndex { $0.isWhitespace } ?? s.endIndex
                out[key] = String(s[j..<end])
                s = s[end...]
            }
        }
        return out
    }

    /// « <name> », « <name attr…> » ou « <x:name …> » ; renvoie l'étendue de la balise ouvrante.
    private static func findOpen(_ s: Substring, _ name: String) -> Range<Substring.Index>? {
        var i = s.startIndex
        while let lt = s[i...].firstIndex(of: "<") {
            guard let gt = s[lt...].firstIndex(of: ">") else { return nil }
            let inner = s[s.index(after: lt)..<gt]
            if !inner.hasPrefix("/") && !inner.hasPrefix("?") && !inner.hasPrefix("!") {
                let tagName = inner.prefix { !$0.isWhitespace && $0 != "/" }
                let local = tagName.split(separator: ":").last.map(String.init) ?? ""
                if local == name && !inner.hasSuffix("/") { return lt..<s.index(after: gt) }
            }
            i = s.index(after: lt)
        }
        return nil
    }

    private static func findClose(_ s: Substring, _ name: String) -> Range<Substring.Index>? {
        var i = s.startIndex
        while let lt = s[i...].range(of: "</") {
            guard let gt = s[lt.upperBound...].firstIndex(of: ">") else { return nil }
            let tagName = s[lt.upperBound..<gt].trimmingCharacters(in: .whitespaces)
            let local = tagName.split(separator: ":").last.map(String.init) ?? ""
            if local == name { return lt.lowerBound..<s.index(after: gt) }
            i = lt.upperBound
        }
        return nil
    }
}
