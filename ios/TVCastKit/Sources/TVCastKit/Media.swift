import Foundation

/// Petits outils sur les vidéos : type devinée d'après l'adresse, titre lisible.
public enum Media {
    /// Type MIME d'après l'extension de l'adresse (sans la requête). Par défaut : MP4.
    public static func guessMime(_ url: String) -> String {
        let path = (URL(string: url)?.path ?? url).lowercased()
        let ext = path.split(separator: ".").last.map(String.init) ?? ""
        switch ext {
        case "m3u8", "m3u": return "application/vnd.apple.mpegurl"
        case "mpd": return "application/dash+xml"
        case "mkv": return "video/x-matroska"
        case "webm": return "video/webm"
        case "avi": return "video/x-msvideo"
        case "mov": return "video/quicktime"
        case "ts", "m2ts", "mts": return "video/mp2t"
        case "mp3": return "audio/mpeg"
        case "m4a", "aac": return "audio/mp4"
        case "flac": return "audio/flac"
        case "jpg", "jpeg": return "image/jpeg"
        case "png": return "image/png"
        default: return "video/mp4"
        }
    }

    public static func isHls(_ url: String, mime: String? = nil) -> Bool {
        (mime ?? guessMime(url)) == "application/vnd.apple.mpegurl"
    }

    /// « Big_Buck_Bunny-1080p.mp4 » → « Big Buck Bunny 1080p ».
    public static func titleFromUrl(_ url: String) -> String {
        guard let u = URL(string: url) else { return url }
        var name = u.lastPathComponent
        if let dot = name.lastIndex(of: "."), name.distance(from: dot, to: name.endIndex) <= 5 { name = String(name[..<dot]) }
        name = name.removingPercentEncoding ?? name
        name = name.replacingOccurrences(of: "_", with: " ").replacingOccurrences(of: "-", with: " ")
            .trimmingCharacters(in: .whitespaces)
        return name.isEmpty || name == "/" ? (u.host ?? url) : name
    }
}
