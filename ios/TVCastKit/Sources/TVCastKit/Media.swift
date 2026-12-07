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

    /// Extension d'un nom de fichier pour la télé (certaines devinent le format au nom).
    public static func ext(forMime mime: String) -> String {
        switch mime {
        case "video/mp2t", "video/mpeg": return "ts"
        case "video/x-matroska": return "mkv"
        case "video/webm": return "webm"
        case "video/x-msvideo": return "avi"
        case "video/quicktime": return "mov"
        case "audio/mpeg": return "mp3"
        case "audio/mp4": return "m4a"
        case "image/jpeg": return "jpg"
        case "image/png": return "png"
        default: return "mp4"
        }
    }

    /// Type annoncé par un site qui désigne vraiment une vidéo, un son ou une image (pas « application/octet-stream »).
    public static func isMediaType(_ t: String) -> Bool {
        t.hasPrefix("video/") || t.hasPrefix("audio/") || t.hasPrefix("image/")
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
