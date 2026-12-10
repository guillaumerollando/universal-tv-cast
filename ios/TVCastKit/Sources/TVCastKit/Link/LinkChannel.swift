import Foundation
#if canImport(Glibc)
import Glibc
#elseif canImport(Darwin)
import Darwin
#endif

/// Une connexion TCP vers l'appli de la télé, le temps d'un échange (une liaison, ou un message et sa réponse).
/// Sur iPhone, l'appli fournit la sienne (Network.framework, vers le service Bonjour) ; [SocketChannel] sert pour une
/// adresse connue et pour les essais sous Linux.
public protocol LinkChannel: AnyObject {
    func send(_ data: Data) async throws
    /// Exactement [count] octets (erreur si la connexion se ferme avant).
    func receive(_ count: Int) async throws -> Data
    func close()
}

public extension LinkChannel {
    func writeFrame(_ o: [String: Any]) async throws { try await send(try LinkWire.frame(o)) }

    func readFrame() async throws -> [String: Any] {
        let n = try LinkWire.frameLength(try await receive(4))
        return try LinkWire.parse(try await receive(n))
    }
}

/// Prise TCP bloquante (POSIX), utilisée hors du fil principal ; délais comme Android (connexion, puis lecture).
public final class SocketChannel: LinkChannel {
    private let fd: Int32
    private let queue = DispatchQueue(label: "tvcast.link.socket")
    private var closed = false
    private let lock = NSLock()

    /// Connexion à [host]:[port] (IPv4 ou IPv6 numérique, ou nom), en [connectTimeout] secondes au plus.
    public static func connect(host: String, port: Int, connectTimeout: Double = 5, readTimeout: Double = 15) async throws -> SocketChannel {
        try await withCheckedThrowingContinuation { (c: CheckedContinuation<SocketChannel, Error>) in
            DispatchQueue.global().async {
                do { c.resume(returning: try SocketChannel(host: host, port: port, connectTimeout: connectTimeout, readTimeout: readTimeout)) }
                catch { c.resume(throwing: error) }
            }
        }
    }

    /// Enrobe une prise déjà connectée (côté serveur des essais).
    public init(fd: Int32, readTimeout: Double = 15) {
        self.fd = fd
        Self.setTimeout(fd, readTimeout)
        Self.noSigPipe(fd)
    }

    private init(host: String, port: Int, connectTimeout: Double, readTimeout: Double) throws {
        var hints = addrinfo()
        hints.ai_family = AF_UNSPEC
        #if canImport(Glibc)
        hints.ai_socktype = Int32(SOCK_STREAM.rawValue)
        #else
        hints.ai_socktype = SOCK_STREAM
        #endif
        var res: UnsafeMutablePointer<addrinfo>?
        guard getaddrinfo(host, String(port), &hints, &res) == 0, let first = res else {
            throw LinkWire.WireError.unreachable(host)
        }
        defer { freeaddrinfo(res) }
        var p: UnsafeMutablePointer<addrinfo>? = first
        var found: Int32 = -1
        while let ai = p, found < 0 {
            p = ai.pointee.ai_next
            let s = socket(ai.pointee.ai_family, ai.pointee.ai_socktype, ai.pointee.ai_protocol)
            if s < 0 { continue }
            if Self.connect(s, ai.pointee.ai_addr, ai.pointee.ai_addrlen, timeoutMs: Int32(connectTimeout * 1000)) { found = s } else { _ = posixClose(s) }
        }
        guard found >= 0 else { throw LinkWire.WireError.unreachable("\(host):\(port)") }
        fd = found
        Self.setTimeout(fd, readTimeout)
        Self.noSigPipe(fd)
    }

    deinit { close() }

    public func close() {
        lock.lock(); defer { lock.unlock() }
        if closed { return }
        closed = true
        _ = posixClose(fd)
    }

    public func send(_ data: Data) async throws {
        try await run {
            try data.withUnsafeBytes { (buf: UnsafeRawBufferPointer) in
                var off = 0
                while off < buf.count {
                    #if canImport(Glibc)
                    let n = Glibc.send(self.fd, buf.baseAddress! + off, buf.count - off, Int32(MSG_NOSIGNAL))
                    #else
                    let n = Darwin.send(self.fd, buf.baseAddress! + off, buf.count - off, 0)
                    #endif
                    if n <= 0 { throw LinkWire.WireError.closed }
                    off += n
                }
            }
        }
    }

    public func receive(_ count: Int) async throws -> Data {
        try await run {
            var out = Data(count: count)
            var off = 0
            try out.withUnsafeMutableBytes { (buf: UnsafeMutableRawBufferPointer) in
                while off < count {
                    let n = recv(self.fd, buf.baseAddress! + off, count - off, 0)
                    if n == 0 { throw LinkWire.WireError.closed }
                    if n < 0 { throw errno == EAGAIN || errno == EWOULDBLOCK ? LinkWire.WireError.timeout : LinkWire.WireError.closed }
                    off += n
                }
            }
            return out
        }
    }

    private func run<T>(_ work: @escaping () throws -> T) async throws -> T {
        try await withCheckedThrowingContinuation { (c: CheckedContinuation<T, Error>) in
            queue.async {
                do { c.resume(returning: try work()) } catch { c.resume(throwing: error) }
            }
        }
    }

    private static func connect(_ s: Int32, _ addr: UnsafeMutablePointer<sockaddr>?, _ len: socklen_t, timeoutMs: Int32) -> Bool {
        let fl = fcntl(s, F_GETFL, 0)
        _ = fcntl(s, F_SETFL, fl | O_NONBLOCK)
        defer { _ = fcntl(s, F_SETFL, fl) }
        #if canImport(Glibc)
        let rc = Glibc.connect(s, addr, len)
        #else
        let rc = Darwin.connect(s, addr, len)
        #endif
        if rc == 0 { return true }
        guard errno == EINPROGRESS else { return false }
        var pfd = pollfd(fd: s, events: Int16(POLLOUT), revents: 0)
        guard poll(&pfd, 1, timeoutMs) == 1 else { return false }
        var err: Int32 = 0
        var l = socklen_t(MemoryLayout<Int32>.size)
        getsockopt(s, SOL_SOCKET, SO_ERROR, &err, &l)
        return err == 0
    }

    private static func setTimeout(_ s: Int32, _ seconds: Double) {
        var tv = timeval()
        tv.tv_sec = Int(seconds)
        #if canImport(Glibc)
        tv.tv_usec = Int((seconds - Double(Int(seconds))) * 1_000_000)
        #else
        tv.tv_usec = Int32((seconds - Double(Int(seconds))) * 1_000_000)
        #endif
        setsockopt(s, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        setsockopt(s, SOL_SOCKET, SO_SNDTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
    }

    private static func noSigPipe(_ s: Int32) {
        #if canImport(Darwin)
        var yes: Int32 = 1
        setsockopt(s, SOL_SOCKET, SO_NOSIGPIPE, &yes, socklen_t(MemoryLayout<Int32>.size))
        #endif
    }
}

@inline(__always) func posixClose(_ fd: Int32) -> Int32 {
    #if canImport(Glibc)
    return Glibc.close(fd)
    #else
    return Darwin.close(fd)
    #endif
}
