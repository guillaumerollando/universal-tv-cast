import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Téléchargement en flux (vidéo relayée vers la télé), avec frein : le téléchargement se met en pause quand la télé
/// lit moins vite que le réseau, pour ne pas garder des centaines de Mo en mémoire.
public final class HttpStream: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    public struct Head: Sendable {
        public let code: Int
        public let headers: [String: String]
        public let finalUrl: String
        public func header(_ name: String) -> String? {
            headers.first { $0.key.caseInsensitiveCompare(name) == .orderedSame }?.value
        }
    }

    private let lock = NSLock()
    private var buffer: [Data] = []
    private var buffered = 0
    private var finished = false
    private var failure: Error?
    private var headCont: CheckedContinuation<Head, Error>?
    private var dataCont: CheckedContinuation<Data?, Error>?
    private var task: URLSessionDataTask?
    private var session: URLSession?
    private var paused = false
    private let highWater = 8 << 20
    private let lowWater = 2 << 20

    /// Ouvre [url] ; renvoie dès que les en-têtes de la réponse sont arrivés.
    public static func open(_ url: String, headers: [String: String] = [:], method: String = "GET", timeout: TimeInterval = 60) async throws -> (HttpStream, Head) {
        guard let u = URL(string: url) else { throw HttpError.badUrl(url) }
        var r = URLRequest(url: u, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: timeout)
        r.httpMethod = method
        for (k, v) in headers { r.setValue(v, forHTTPHeaderField: k) }
        if r.value(forHTTPHeaderField: "User-Agent") == nil { r.setValue(Http.userAgent, forHTTPHeaderField: "User-Agent") }
        let s = HttpStream()
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.urlCache = nil
        let session = URLSession(configuration: config, delegate: s, delegateQueue: nil)
        s.session = session
        let head = try await withCheckedThrowingContinuation { (c: CheckedContinuation<Head, Error>) in
            s.lock.lock()
            s.headCont = c
            s.task = session.dataTask(with: r)
            s.lock.unlock()
            s.task?.resume()
        }
        return (s, head)
    }

    /// Prochain morceau reçu ; nil à la fin.
    public func next() async throws -> Data? {
        try await withCheckedThrowingContinuation { (c: CheckedContinuation<Data?, Error>) in
            lock.lock()
            if !buffer.isEmpty {
                let d = buffer.removeFirst()
                buffered -= d.count
                let resume = paused && buffered < lowWater
                if resume { paused = false }
                lock.unlock()
                if resume { task?.resume() }
                c.resume(returning: d)
            } else if let e = failure {
                lock.unlock(); c.resume(throwing: e)
            } else if finished {
                lock.unlock(); c.resume(returning: nil)
            } else {
                dataCont = c
                lock.unlock()
            }
        }
    }

    public func cancel() {
        task?.cancel()
        session?.invalidateAndCancel()
    }

    // MARK: URLSessionDataDelegate

    public func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                           completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let h = response as? HTTPURLResponse
        var hs: [String: String] = [:]
        for (k, v) in h?.allHeaderFields ?? [:] { hs["\(k)"] = "\(v)" }
        lock.lock()
        let c = headCont
        headCont = nil
        lock.unlock()
        c?.resume(returning: Head(code: h?.statusCode ?? 0, headers: hs, finalUrl: response.url?.absoluteString ?? ""))
        completionHandler(.allow)
    }

    public func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        lock.lock()
        if let c = dataCont {
            dataCont = nil
            lock.unlock()
            c.resume(returning: data)
            return
        }
        buffer.append(data)
        buffered += data.count
        let pause = !paused && buffered > highWater
        if pause { paused = true }
        lock.unlock()
        if pause { dataTask.suspend() }
    }

    public func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        lock.lock()
        let hc = headCont
        headCont = nil
        let dc = dataCont
        dataCont = nil
        if let error { failure = error } else { finished = true }
        lock.unlock()
        if let hc { hc.resume(throwing: error ?? HttpError.status(0)) }
        if let dc {
            if let error { dc.resume(throwing: error) } else { dc.resume(returning: nil) }
        }
        session.finishTasksAndInvalidate()
    }
}
