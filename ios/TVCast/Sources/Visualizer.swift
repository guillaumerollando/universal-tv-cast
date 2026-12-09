import Foundation
import CoreGraphics
import UIKit
import AVFoundation
import Accelerate

// Visualiseurs de musique du mode Ambiance (pack soutien), portés d'Android (Visualizer.kt, VizScenes.kt,
// VizShaders.kt, Spectrum.kt). Le son de la radio est décodé sur le téléphone (AVAudioConverter), analysé (FFT vDSP,
// 48 bandes log), puis chaque image (25 i/s, 1920 × 1080) est dessinée en Core Graphics. Les scènes qu'Android calcule
// sur la carte graphique (AGSL) sont calculées ici point par point en petit, sur tous les cœurs, puis agrandies.

// MARK: - Constantes et outils

fileprivate let OUT_W: CGFloat = 1920
fileprivate let OUT_H: CGFloat = 1080
fileprivate let BANDS = 48
fileprivate let WAVE = 256
fileprivate let specN = 2048
fileprivate let specLog2n: vDSP_Length = 11
fileprivate let twoPi: Float = 6.2831853
fileprivate let deviceRGB = CGColorSpaceCreateDeviceRGB()

@inline(__always) fileprivate func fmodp(_ a: CGFloat, _ m: CGFloat) -> CGFloat {
    let r = a.truncatingRemainder(dividingBy: m)
    return r < 0 ? r + m : r
}
@inline(__always) fileprivate func clampC(_ x: CGFloat, _ lo: CGFloat, _ hi: CGFloat) -> CGFloat { x > lo ? (x < hi ? x : hi) : lo }
@inline(__always) fileprivate func fractf(_ x: Float) -> Float { x - floorf(x) }
/// mod() des shaders : toujours positif.
@inline(__always) fileprivate func gmod(_ x: Float, _ y: Float) -> Float { x - y * floorf(x / y) }
/// Borne (un NaN devient la borne basse : jamais de plantage à la conversion en entier).
@inline(__always) fileprivate func clampF(_ x: Float, _ lo: Float, _ hi: Float) -> Float { x > lo ? (x < hi ? x : hi) : lo }
@inline(__always) fileprivate func sstep(_ e0: Float, _ e1: Float, _ x: Float) -> Float {
    let t = clampF((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)
}
@inline(__always) fileprivate func mix3(_ a: SIMD3<Float>, _ b: SIMD3<Float>, _ t: Float) -> SIMD3<Float> { a + (b - a) * t }
@inline(__always) fileprivate func c255(_ r: Float, _ g: Float, _ b: Float) -> SIMD3<Float> { SIMD3<Float>(r / 255, g / 255, b / 255) }
@inline(__always) fileprivate func pack(_ c: SIMD3<Float>) -> UInt32 {
    let r = UInt32(clampF(c.x, 0, 1) * 255 + 0.5)
    let g = UInt32(clampF(c.y, 0, 1) * 255 + 0.5)
    let b = UInt32(clampF(c.z, 0, 1) * 255 + 0.5)
    return 0xFF00_0000 | (r << 16) | (g << 8) | b
}

/// Hasard reproductible (les maquettes Android tirent leurs formes avec une graine fixe).
fileprivate struct Rng {
    private var s: UInt64
    init(_ seed: UInt64) { s = seed &* 0x9E37_79B9_7F4A_7C15 &+ 1 }
    mutating func next() -> UInt64 {
        s &+= 0x9E37_79B9_7F4A_7C15
        var z = s
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return z ^ (z >> 31)
    }
    mutating func f() -> CGFloat { CGFloat(next() >> 11) / CGFloat(UInt64(1) << 53) }
    mutating func int(_ n: Int) -> Int { Int(next() % UInt64(max(1, n))) }
}

/// Couleur (composantes 0…1), à la manière des entiers ARGB d'Android.
fileprivate struct RGBA {
    var r: CGFloat, g: CGFloat, b: CGFloat, a: CGFloat
    init(_ r: CGFloat, _ g: CGFloat, _ b: CGFloat, _ a: CGFloat = 1) { self.r = r; self.g = g; self.b = b; self.a = a }
    init(hex: UInt32) {
        self.init(CGFloat((hex >> 16) & 0xFF) / 255, CGFloat((hex >> 8) & 0xFF) / 255, CGFloat(hex & 0xFF) / 255, 1)
    }
    /// Comme rgb() d'Android : valeurs 0…255, bornées.
    static func rgb(_ r: CGFloat, _ g: CGFloat, _ b: CGFloat, _ a: CGFloat = 255) -> RGBA {
        RGBA(clampC(r, 0, 255) / 255, clampC(g, 0, 255) / 255, clampC(b, 0, 255) / 255, clampC(a, 0, 255) / 255)
    }
    static let white = RGBA(1, 1, 1, 1)
    /// Transparence 0…255 (alpha()/withA() d'Android).
    func withA(_ a255: CGFloat) -> RGBA { RGBA(r, g, b, clampC(a255, 0, 255) / 255) }
    func withAlphaF(_ f: CGFloat) -> RGBA { RGBA(r, g, b, clampC(f, 0, 1)) }
    /// Mélange opaque (mix() d'Android).
    func mix(_ o: RGBA, _ t: CGFloat) -> RGBA { RGBA(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t, 1) }
    func scaled(_ k: CGFloat) -> RGBA { RGBA(min(1, r * k), min(1, g * k), min(1, b * k), a) }
    func lighter(_ d: CGFloat) -> RGBA { RGBA(min(1, r + d), min(1, g + d), min(1, b + d), a) }
    /// Color.HSVToColor : teinte en degrés.
    static func hsv(_ h: CGFloat, _ s: CGFloat, _ v: CGFloat) -> RGBA {
        guard h.isFinite else { return RGBA(v, v, v) }
        let hh = fmodp(h, 360) / 60
        let i = min(5, max(0, Int(hh)))
        let f = hh - CGFloat(i)
        let p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f))
        switch i {
        case 0: return RGBA(v, t, p)
        case 1: return RGBA(q, v, p)
        case 2: return RGBA(p, v, t)
        case 3: return RGBA(p, q, v)
        case 4: return RGBA(t, p, v)
        default: return RGBA(v, p, q)
        }
    }
}

fileprivate func gradient(_ stops: [(CGFloat, RGBA)]) -> CGGradient? {
    var comps = [CGFloat]()
    comps.reserveCapacity(stops.count * 4)
    var locs = [CGFloat]()
    for (l, c) in stops {
        comps.append(c.r); comps.append(c.g); comps.append(c.b); comps.append(c.a)
        locs.append(l)
    }
    return CGGradient(colorSpace: deviceRGB, colorComponents: comps, locations: locs, count: stops.count)
}

/// Rectangle arrondi sans faire planter Core Graphics (rayon borné à la moitié du côté).
fileprivate func addRound(_ p: CGMutablePath, _ r: CGRect, _ rad: CGFloat) {
    guard r.width > 0, r.height > 0 else { return }
    let k = max(0, min(rad, r.width / 2, r.height / 2))
    if k <= 0.01 { p.addRect(r) } else { p.addRoundedRect(in: r, cornerWidth: k, cornerHeight: k) }
}

/// Remplit [path] d'un dégradé linéaire de [p0] à [p1].
fileprivate func fillGradient(_ c: CGContext, _ path: CGPath, _ g: CGGradient?, _ p0: CGPoint, _ p1: CGPoint) {
    guard let g, !path.isEmpty else { return }
    c.saveGState()
    c.addPath(path)
    c.clip()
    c.drawLinearGradient(g, start: p0, end: p1, options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
    c.restoreGState()
}

/// Remplit le rectangle [r] d'un dégradé vertical de [y0] à [y1].
fileprivate func vfill(_ c: CGContext, _ g: CGGradient?, _ r: CGRect, _ y0: CGFloat, _ y1: CGFloat) {
    guard let g else { return }
    c.saveGState()
    c.clip(to: r)
    c.drawLinearGradient(g, start: CGPoint(x: 0, y: y0), end: CGPoint(x: 0, y: y1), options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
    c.restoreGState()
}

fileprivate extension CGContext {
    func setFill(_ c: RGBA) { setFillColor(red: c.r, green: c.g, blue: c.b, alpha: c.a) }
    func setStroke(_ c: RGBA) { setStrokeColor(red: c.r, green: c.g, blue: c.b, alpha: c.a) }
    func circ(_ x: CGFloat, _ y: CGFloat, _ r: CGFloat, _ col: RGBA) {
        guard r > 0, col.a > 0.001 else { return }
        setFill(col)
        fillEllipse(in: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2))
    }
    func oval(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat, _ col: RGBA) {
        guard col.a > 0.001 else { return }
        setFill(col)
        fillEllipse(in: CGRect(x: x0, y: y0, width: x1 - x0, height: y1 - y0))
    }
    func seg(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat, _ col: RGBA, _ wd: CGFloat) {
        guard col.a > 0.001 else { return }
        setStroke(col)
        setLineWidth(wd)
        move(to: CGPoint(x: x0, y: y0))
        addLine(to: CGPoint(x: x1, y: y1))
        strokePath()
    }
    /// Polygone (x0, y0, x1, y1…), plein ou tracé.
    func poly(_ pts: [CGFloat], _ col: RGBA, closed: Bool = true, stroke: CGFloat = 0) {
        guard pts.count >= 4, col.a > 0.001 else { return }
        move(to: CGPoint(x: pts[0], y: pts[1]))
        var i = 2
        while i + 1 < pts.count { addLine(to: CGPoint(x: pts[i], y: pts[i + 1])); i += 2 }
        if closed { closePath() }
        if stroke > 0 { setStroke(col); setLineWidth(stroke); strokePath() } else { setFill(col); fillPath() }
    }
}

// MARK: - Bruit des shaders (mêmes formules que le préambule AGSL d'Android)

fileprivate func shHash(_ x: Float, _ y: Float) -> Float {
    var px = fractf(x * 123.34), py = fractf(y * 456.21)
    let d = px * (px + 45.32) + py * (py + 45.32)
    px += d; py += d
    return fractf(px * py)
}
fileprivate func h2(_ a: Float, _ b: Float) -> Float { shHash(a * 7.13 + 0.5, b * 3.71 + 0.25) }

/// Le treillis du bruit est replié dans [0, 289) : on précalcule ses 289 × 289 valeurs une fois.
fileprivate let noiseTab: UnsafeMutablePointer<Float> = {
    let p = UnsafeMutablePointer<Float>.allocate(capacity: 289 * 289)
    for i in 0..<289 { for j in 0..<289 { p[i * 289 + j] = shHash(Float(i), Float(j)) } }
    return p
}()

@inline(__always) fileprivate func vnoise(_ x: Float, _ y: Float) -> Float {
    let fx = floorf(x), fy = floorf(y)
    guard abs(fx) < 1e9, abs(fy) < 1e9 else { return 0 }
    let ux = x - fx, uy = y - fy
    let sx = ux * ux * (3 - 2 * ux), sy = uy * uy * (3 - 2 * uy)
    var ix = Int(fx) % 289; if ix < 0 { ix += 289 }
    var iy = Int(fy) % 289; if iy < 0 { iy += 289 }
    let jx = ix == 288 ? 0 : ix + 1, jy = iy == 288 ? 0 : iy + 1
    let t = noiseTab
    let a = t[ix * 289 + iy], b = t[jx * 289 + iy], c = t[ix * 289 + jy], d = t[jx * 289 + jy]
    let ab = a + (b - a) * sx, cd = c + (d - c) * sx
    return ab + (cd - ab) * sy
}

@inline(__always) fileprivate func fbm(_ x0: Float, _ y0: Float) -> Float {
    var s: Float = 0, a: Float = 0.5, x = x0, y = y0
    for _ in 0..<4 {
        s += a * vnoise(x, y)
        let nx = x * 1.6 + y * 1.2 + 3.1
        let ny = -x * 1.2 + y * 1.6 + 1.7
        x = nx; y = ny
        a *= 0.5
    }
    return s
}

@inline(__always) fileprivate func hsv3(_ h: Float, _ s: Float, _ v: Float) -> SIMD3<Float> {
    let px = abs(fractf(h + 1) * 6 - 3)
    let py = abs(fractf(h + 2.0 / 3.0) * 6 - 3)
    let pz = abs(fractf(h + 1.0 / 3.0) * 6 - 3)
    let c = SIMD3<Float>(clampF(px - 1, 0, 1), clampF(py - 1, 0, 1), clampF(pz - 1, 0, 1))
    return (SIMD3<Float>(repeating: 1 - s) + c * s) * v
}

/// Petite image calculée point par point (une ligne par tâche, sur tous les cœurs), puis agrandie en lissant.
fileprivate final class PixelCanvas {
    let w: Int, h: Int
    private let rowStride: Int
    private let ctx: CGContext
    private let px: UnsafeMutablePointer<UInt32>

    init?(w: Int, h: Int) {
        guard let c = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: deviceRGB,
                                bitmapInfo: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue),
              let d = c.data else { return nil }
        self.w = w; self.h = h
        rowStride = c.bytesPerRow / 4
        ctx = c
        px = d.bindMemory(to: UInt32.self, capacity: rowStride * h)
    }

    /// [row] reçoit le numéro de ligne (0 = en haut) et ses points (format BGRX : 0xFFRRGGBB).
    func render(_ row: (Int, UnsafeMutablePointer<UInt32>) -> Void) {
        let base = px, st = rowStride
        DispatchQueue.concurrentPerform(iterations: h) { y in row(y, base + y * st) }
    }

    /// Dessine l'image agrandie dans [rect] d'un contexte en repère UIKit (y vers le bas).
    func blit(to c: CGContext, _ rect: CGRect) {
        guard let img = ctx.makeImage() else { return }
        c.saveGState()
        c.interpolationQuality = .medium
        c.translateBy(x: 0, y: rect.minY + rect.maxY)
        c.scaleBy(x: 1, y: -1)
        c.draw(img, in: rect)
        c.restoreGState()
    }
}

// MARK: - Analyse du son (Spectrum.kt)

/// Décode les trames de la radio (MP3 ou AAC ADTS) en PCM, puis en tire 48 bandes de fréquences (grave → aigu,
/// échelle logarithmique), une courte forme d'onde et un niveau. Pas de calage sur l'heure du flux : on garde la
/// dernière mesure (le lissage se fait au dessin, comme sur Android).
fileprivate final class SoundSpectrum: @unchecked Sendable {
    private let queue = DispatchQueue(label: "ambiance-spectrum", qos: .utility)
    private let lock = NSLock()
    // Partagé (sous verrou).
    private var backlog = 0
    private var outBands = [Float](repeating: 0, count: BANDS)
    private var outWave = [Float](repeating: 0, count: WAVE)
    private var outLevel: Float = 0
    private var outReady = false

    // File d'analyse uniquement.
    private var converter: AVAudioConverter?
    private var inBuf: AVAudioCompressedBuffer?
    private var outBuf: AVAudioPCMBuffer?
    private var formatKey = ""
    private var silent = 0
    private var rate: Double
    private var ring = [Float](repeating: 0, count: specN)
    private var ringPos = 0
    /// Gain automatique : la plus forte valeur récente (chaque radio a son volume).
    private var peak: Float = 1e-3
    private var waveAmp: Float = 0.05
    private let hann: [Float]
    private var windowed = [Float](repeating: 0, count: specN)
    private var re = [Float](repeating: 0, count: specN / 2)
    private var im = [Float](repeating: 0, count: specN / 2)
    private var mags = [Float](repeating: 0, count: specN / 2)
    private var bands = [Float](repeating: 0, count: BANDS)
    private var raw = [Float](repeating: 0, count: WAVE)
    private var wave = [Float](repeating: 0, count: WAVE)
    private let fftSetup: FFTSetup?

    init(sampleRate: Int) {
        rate = Double(max(8000, sampleRate))
        var h = [Float](repeating: 0, count: specN)
        for i in 0..<specN { h[i] = Float(0.5 - 0.5 * cos(2 * Double.pi * Double(i) / Double(specN - 1))) }
        hann = h
        fftSetup = vDSP_create_fftsetup(specLog2n, FFTRadix(kFFTRadix2))
    }

    deinit { if let s = fftSetup { vDSP_destroy_fftsetup(s) } }

    /// Une trame son ; ignorée si l'analyse prend du retard.
    func feed(_ frame: Data) {
        lock.lock()
        if backlog > 120 { lock.unlock(); return }
        backlog += 1
        lock.unlock()
        queue.async { [self] in
            decode(frame)
            lock.lock(); backlog -= 1; lock.unlock()
        }
    }

    /// Copie la dernière mesure ; rend son niveau, ou nil s'il n'y en a pas encore.
    func latest(_ b: inout [Float], _ w: inout [Float]) -> Float? {
        lock.lock(); defer { lock.unlock() }
        guard outReady else { return nil }
        for i in 0..<BANDS { b[i] = outBands[i] }
        for i in 0..<WAVE { w[i] = outWave[i] }
        return outLevel
    }

    private func decode(_ frame: Data) {
        let bytes = [UInt8](frame)
        guard bytes.count >= 4, bytes[0] == 0xFF else { return }
        let aac = (bytes[1] & 0xF6) == 0xF0
        var start = 0, sr = 44100, ch = 2, fpp = 1152, obj = 2
        if aac {
            guard bytes.count > 9 else { return }
            start = (bytes[1] & 1) == 1 ? 7 : 9
            obj = Int((bytes[2] >> 6) & 3) + 1
            let sf = Int((bytes[2] >> 2) & 0xF)
            let rates = [96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350]
            sr = sf < rates.count ? rates[sf] : 44100
            let c = (Int(bytes[2] & 1) << 2) | Int((bytes[3] >> 6) & 3)
            ch = c == 0 ? 2 : c
            fpp = 1024
        } else {
            // MPEG-1/2/2.5 couche III.
            guard (bytes[1] & 0xE0) == 0xE0, ((bytes[1] >> 1) & 3) == 1 else { return }
            let ver = Int((bytes[1] >> 3) & 3)
            let idx = Int((bytes[2] >> 2) & 3)
            guard idx < 3, ver != 1 else { return }
            let table = ver == 3 ? [44100, 48000, 32000] : ver == 2 ? [22050, 24000, 16000] : [11025, 12000, 8000]
            sr = table[idx]
            ch = ((bytes[3] >> 6) & 3) == 3 ? 1 : 2
            fpp = ver == 3 ? 1152 : 576
        }
        // Plus de deux voies (rare en radio) : pas d'analyse.
        guard ch <= 2 else { return }
        let key = "\(aac)-\(sr)-\(ch)-\(obj)"
        if key != formatKey { open(aac: aac, rate: sr, channels: ch, framesPerPacket: fpp, object: obj, key: key) }
        guard let conv = converter, let inBuf = inBuf, let outBuf = outBuf else { return }

        let len = bytes.count - start
        guard len > 0, len <= inBuf.maximumPacketSize else { return }
        bytes.withUnsafeBytes { src in
            if let b = src.baseAddress { inBuf.data.copyMemory(from: b.advanced(by: start), byteCount: len) }
        }
        inBuf.byteLength = UInt32(len)
        inBuf.packetCount = 1
        if let pd = inBuf.packetDescriptions {
            pd[0] = AudioStreamPacketDescription(mStartOffset: 0, mVariableFramesInPacket: 0, mDataByteSize: UInt32(len))
        }
        outBuf.frameLength = 0
        var given = false
        var error: NSError?
        let status = conv.convert(to: outBuf, error: &error) { _, st in
            if given { st.pointee = .noDataNow; return nil }
            given = true
            st.pointee = .haveData
            return inBuf
        }
        // Un décodeur qui bute (trame abîmée, changement de format) est refait à la trame suivante.
        if status == .error { formatKey = ""; converter = nil; return }
        let frames = Int(outBuf.frameLength)
        if frames == 0 {
            silent += 1
            // Trop de trames sans rien en sortie : décodeur muet, refait.
            if silent > 80 { formatKey = ""; converter = nil }
            return
        }
        silent = 0
        guard let chans = outBuf.floatChannelData else { return }
        let nc = max(1, Int(outBuf.format.channelCount))
        let inv = 1 / Float(nc)
        for i in 0..<frames {
            var s: Float = 0
            for c in 0..<nc { s += chans[c][i] }
            s *= inv
            ring[ringPos] = s.isFinite ? s : 0
            ringPos = (ringPos + 1) & (specN - 1)
        }
        analyse()
    }

    private func open(aac: Bool, rate sr: Int, channels ch: Int, framesPerPacket fpp: Int, object obj: Int, key: String) {
        converter = nil; inBuf = nil; outBuf = nil
        formatKey = key
        silent = 0
        var asbd = AudioStreamBasicDescription(
            mSampleRate: Double(sr), mFormatID: aac ? kAudioFormatMPEG4AAC : kAudioFormatMPEGLayer3,
            mFormatFlags: aac ? UInt32(obj) : 0, mBytesPerPacket: 0, mFramesPerPacket: UInt32(fpp), mBytesPerFrame: 0,
            mChannelsPerFrame: UInt32(ch), mBitsPerChannel: 0, mReserved: 0)
        guard let inF = AVAudioFormat(streamDescription: &asbd),
              let outF = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: Double(sr), channels: AVAudioChannelCount(ch), interleaved: false),
              let conv = AVAudioConverter(from: inF, to: outF),
              let ob = AVAudioPCMBuffer(pcmFormat: outF, frameCapacity: 8192) else { return }
        inBuf = AVAudioCompressedBuffer(format: inF, packetCapacity: 1, maximumPacketSize: 8192)
        outBuf = ob
        converter = conv
        rate = Double(sr)
    }

    /// Spectre et forme d'onde des [specN] derniers échantillons.
    private func analyse() {
        let n = specN
        var sum: Float = 0
        for i in 0..<n {
            let v = ring[(ringPos + i) & (n - 1)]
            windowed[i] = v * hann[i]
            sum += v * v
        }
        let level = sqrtf(sum / Float(n))
        guard let setup = fftSetup else { return }
        re.withUnsafeMutableBufferPointer { rp in
            im.withUnsafeMutableBufferPointer { ip in
                guard let rb = rp.baseAddress, let ib = ip.baseAddress else { return }
                var split = DSPSplitComplex(realp: rb, imagp: ib)
                windowed.withUnsafeBufferPointer { wp in
                    guard let wb = wp.baseAddress else { return }
                    wb.withMemoryRebound(to: DSPComplex.self, capacity: n / 2) { cp in
                        vDSP_ctoz(cp, 2, &split, 1, vDSP_Length(n / 2))
                    }
                }
                vDSP_fft_zrip(setup, &split, 1, specLog2n, FFTDirection(kFFTDirection_Forward))
            }
        }
        // vDSP_fft_zrip rend deux fois la transformée usuelle : × 0,5 pour retrouver les valeurs d'Android.
        for i in 1..<(n / 2) { mags[i] = 0.5 * sqrtf(re[i] * re[i] + im[i] * im[i]) }
        let lo = log(40.0), hi = log(min(16000.0, rate / 2))
        var top: Float = 0
        for b in 0..<BANDS {
            let f0 = exp(lo + (hi - lo) * Double(b) / Double(BANDS))
            let f1 = exp(lo + (hi - lo) * Double(b + 1) / Double(BANDS))
            let i0 = max(1, Int(f0 * Double(n) / rate))
            let i1 = max(i0 + 1, Int(f1 * Double(n) / rate))
            var m: Float = 0
            var i = i0
            while i < min(i1, n / 2) { m = max(m, mags[i]); i += 1 }
            // Un peu plus de poids aux aigus (naturellement plus faibles), puis échelle « oreille » (racine).
            let v = sqrtf(m * (1 + 1.5 * Float(b) / Float(BANDS)))
            bands[b] = v.isFinite ? v : 0
            top = max(top, bands[b])
        }
        peak = max(0.05, max(top, peak * 0.995))
        for b in 0..<BANDS { bands[b] = clampF(bands[b] / peak, 0, 1) }
        // Forme d'onde : les 512 derniers échantillons (un point sur deux), recentrés, gain automatique.
        var mean: Float = 0
        for i in 0..<WAVE { raw[i] = ring[(ringPos + n - WAVE * 2 + i * 2) & (n - 1)]; mean += raw[i] }
        mean /= Float(WAVE)
        var amp: Float = 0
        for v in raw { amp = max(amp, abs(v - mean)) }
        waveAmp = max(0.02, max(amp, waveAmp * 0.97))
        for i in 0..<WAVE { wave[i] = clampF((raw[i] - mean) * 0.8 / waveAmp, -1, 1) }
        lock.lock()
        for i in 0..<BANDS { outBands[i] = bands[i] }
        for i in 0..<WAVE { outWave[i] = wave[i] }
        outLevel = clampF(level * 4, 0, 1)
        outReady = true
        lock.unlock()
    }
}

// MARK: - Ce que les scènes savent du son

fileprivate final class Snd {
    var t: CGFloat = 0, bass: CGFloat = 0, pulse: CGFloat = 0, kick: CGFloat = 0, level: CGFloat = 0, hue: CGFloat = 0
    /// Secondes depuis le dernier battement net.
    var beatAge: CGFloat = 9
    /// 1 au battement, puis retombe en un quart de seconde environ.
    var hit: CGFloat { exp(-beatAge * 5) }
    var soft = [CGFloat](repeating: 0, count: BANDS)
    /// Spectre adouci à la position [pos] (0 = grave, 1 = aigu), interpolé entre deux bandes.
    func band(_ pos: CGFloat) -> CGFloat {
        let q = clampC(pos, 0, 1) * 0.85 * CGFloat(BANDS - 1)
        let i0 = min(Int(q), BANDS - 2)
        let fr = q - CGFloat(i0)
        return soft[i0] * (1 - fr) + soft[i0 + 1] * fr
    }
}

fileprivate protocol VizScene: AnyObject {
    func draw(_ c: CGContext, _ s: Snd)
}

// MARK: - Visualiseur

/// Visualiseurs de l'ambiance : une palette vivante qui part de la couleur de l'appli, dérive avec le temps, saute un
/// peu à chaque battement et penche vers le chaud ou le froid selon le son ; sur fond sombre.
final class Visualizer: @unchecked Sendable {
    /// Du plus réactif (qui bat au rythme) au plus calme ; puis les scènes. Même ordre qu'Android.
    static let allStyles: [String] = [
        "bars", "circle", "wave", "stars", "tunnel", "rings", "mandala", "groovy", "hills", "lights",
        "synthwave", "disco", "memphis", "japan_sea", "cutouts", "stained_glass", "kaleido", "lava", "jellyfish",
        "magic_fire", "nebula", "light_heart", "light_dance",
    ]
    static let defaultSet: [String] = ["bars"]

    /// Clé du nom traduit (R.string.viz_* d'Android).
    static func labelKey(_ style: String) -> String {
        switch style {
        case "japan_sea": return "viz_japan"
        case "stained_glass": return "viz_glass"
        case "jellyfish": return "viz_jelly"
        case "magic_fire": return "viz_magicfire"
        case "light_heart": return "viz_heart"
        case "light_dance": return "viz_dance"
        default: return "viz_" + style
        }
    }
    static func descKey(_ style: String) -> String { labelKey(style) + "_desc" }

    private let sound: SoundSpectrum
    private let lock = NSLock()
    // Sous verrou.
    private let playlist: [String]
    private var index = 0
    private var shownAt: TimeInterval
    private let seconds: TimeInterval
    private var accentColor = UIColor(red: 0x16 / 255.0, green: 0xA3 / 255.0, blue: 0xB8 / 255.0, alpha: 1)
    private var hueDirty = true

    init(styles: [String], sampleRate: Int, seconds: TimeInterval) {
        let list = styles.filter { Visualizer.allStyles.contains($0) }
        playlist = list.isEmpty ? Visualizer.defaultSet : list
        self.seconds = max(10, seconds)
        sound = SoundSpectrum(sampleRate: sampleRate)
        let now = Date.timeIntervalSinceReferenceDate
        shownAt = now
        start = now
    }

    /// Une trame MP3 ou AAC ADTS (en-tête compris), depuis n'importe quel fil.
    func feed(_ frame: Data) { sound.feed(frame) }

    /// Couleur de départ de la palette (couleur de l'appli).
    var accent: UIColor {
        get { lock.lock(); defer { lock.unlock() }; return accentColor }
        set { lock.lock(); accentColor = newValue; hueDirty = true; lock.unlock() }
    }

    /// Le style affiché en ce moment.
    var current: String {
        lock.lock(); defer { lock.unlock() }
        return playlist[index % playlist.count]
    }

    /// Passe tout de suite au visualiseur suivant de la liste.
    func next() {
        lock.lock()
        index = (index + 1) % playlist.count
        shownAt = Date.timeIntervalSinceReferenceDate
        lock.unlock()
    }

    // MARK: État du dessin (fil du dessin uniquement)

    private let W = OUT_W
    private let H = OUT_H
    private let n = BANDS
    private var start: TimeInterval
    private var frameBands = [Float](repeating: 0, count: BANDS)
    private var frameWave = [Float](repeating: 0, count: WAVE)
    /// Valeurs lissées (montée rapide, descente douce) et crêtes qui retombent lentement.
    private var smooth = [CGFloat](repeating: 0, count: BANDS)
    private var peaks = [CGFloat](repeating: 0, count: BANDS)
    /// Spectre adouci entre bandes voisines.
    private var soft = [CGFloat](repeating: 0, count: BANDS)
    private var bass: CGFloat = 0
    private var level: CGFloat = 0
    private var phase: CGFloat = 0
    private var bassAvg: CGFloat = 0
    /// Le battement, adouci (monte vite mais pas d'un coup, redescend lentement).
    private var pulse: CGFloat = 0
    /// 0…1 : un battement vient de tomber (retombe vite).
    private var kick: CGFloat = 0
    private var hue: CGFloat = 0
    private var hueNow: CGFloat = 0
    private var centroidSm: CGFloat = 0.4
    private var colA = RGBA(0, 0, 0)
    private var colB = RGBA(0, 0, 0)
    private var t: CGFloat = 0
    private var bgBass: CGFloat = 0
    private let snd = Snd()
    private var scenes: [String: VizScene] = [:]

    /// Couleur de la palette du moment : [t] de 0 (teinte principale) à 1 (140° plus loin), vive et lumineuse.
    private func pal(_ t: CGFloat) -> RGBA { RGBA.hsv(hueNow + t * 140, 0.72, 1) }

    /// Dessine l'image : [ctx] 1920 × 1080 en repère UIKit (origine en haut à gauche), fond déjà noir.
    func draw(_ ctx: CGContext, _ size: CGSize, _ time: TimeInterval) {
        lock.lock()
        if playlist.count > 1 && time - shownAt >= seconds {
            index = (index + 1) % playlist.count
            shownAt = time
        }
        let st = playlist[index % playlist.count]
        let refreshHue = hueDirty
        hueDirty = false
        let acc = accentColor
        lock.unlock()

        let lv = sound.latest(&frameBands, &frameWave)
        update(has: lv != nil, level: lv ?? 0, time: time, accent: refreshHue ? acc : nil)

        ctx.saveGState()
        defer { ctx.restoreGState() }
        if size.width > 0, size.height > 0, size.width != W || size.height != H {
            ctx.scaleBy(x: size.width / W, y: size.height / H)
        }
        ctx.setLineCap(.round)
        ctx.setLineJoin(.round)
        switch st {
        case "bars": background(ctx); bars(ctx)
        case "circle": background(ctx); circle(ctx)
        case "wave": background(ctx); wave(ctx)
        case "hills": background(ctx); hills(ctx)
        case "stars": background(ctx); starfield(ctx)
        case "rings": background(ctx); rings(ctx)
        case "tunnel": background(ctx); tunnel(ctx)
        case "mandala": background(ctx); mandala(ctx)
        case "groovy": groovy(ctx)
        case "lights": background(ctx); lights(ctx)
        default: scene(ctx, st)
        }
    }

    private func update(has: Bool, level lv: Float, time: TimeInterval, accent acc: UIColor?) {
        let dt: CGFloat = 1.0 / 25
        t = CGFloat(time - start)
        @inline(__always) func fb(_ i: Int) -> CGFloat {
            guard has else { return 0 }
            let v = frameBands[i]
            return v.isFinite ? CGFloat(v) : 0
        }
        for i in 0..<n {
            let v = fb(i)
            smooth[i] = v > smooth[i] ? smooth[i] + (v - smooth[i]) * 0.6 : smooth[i] - (smooth[i] - v) * 0.18
            peaks[i] = max(smooth[i], peaks[i] - 0.012)
        }
        let b = (smooth[0] + smooth[1] + smooth[2] + smooth[3] + smooth[4]) / 5
        bass = b > bass ? bass + (b - bass) * 0.5 : bass - (bass - b) * 0.12
        let lvl: CGFloat = has && lv.isFinite ? CGFloat(lv) : 0
        level += (lvl - level) * 0.2
        phase += dt * (0.4 + bass * 2.5)
        // Battement (« kick ») : les basses passent nettement au-dessus de leur moyenne récente.
        let raw = (fb(0) + fb(1) + fb(2) + fb(3) + fb(4)) / 5
        bassAvg += (raw - bassAvg) * 0.04
        kick = max(kick * 0.86, clampC((raw - bassAvg * 1.18) * 4, 0, 1))
        pulse += (kick - pulse) * (kick > pulse ? 0.3 : 0.08)
        // Couleurs vivantes : la teinte de départ dérive doucement, saute un peu à chaque battement, et penche vers
        // le chaud (basses) ou le froid (aigus) selon où se trouve l'énergie du son.
        var num: CGFloat = 0, den: CGFloat = 0
        for i in 0..<n { num += smooth[i] * CGFloat(i); den += smooth[i] }
        let centroid = den > 0.01 ? num / den / CGFloat(n) : 0.5
        if let acc {
            var h: CGFloat = 0, s: CGFloat = 0, v: CGFloat = 0, a: CGFloat = 0
            if acc.getHue(&h, saturation: &s, brightness: &v, alpha: &a) { hue = h * 360 }
        }
        hue = fmodp(hue + dt * 4 + kick * 1.2, 360)
        centroidSm += (centroid - centroidSm) * 0.05
        hueNow = hue + (centroidSm - 0.4) * 120
        colA = pal(0)
        colB = pal(1)
        bgBass += (bass - bgBass) * 0.04
    }

    /// Fond : noir bleuté, avec une lueur de la couleur de l'appli qui respire avec les basses.
    private func background(_ c: CGContext) {
        c.setFill(RGBA(hex: 0x07080C))
        c.fill(CGRect(x: 0, y: 0, width: W, height: H))
        guard let g = gradient([(0, colA.withA(40 + 70 * bgBass)), (0.55, colB.withA(18)), (1, colB.withA(0))]) else { return }
        let p = CGPoint(x: W / 2, y: H * 0.55)
        c.drawRadialGradient(g, startCenter: p, startRadius: 0, endCenter: p, endRadius: W * (0.55 + bgBass * 0.25), options: [])
    }

    /// Halo lumineux (dégradé radial).
    private func glow(_ c: CGContext, _ x: CGFloat, _ y: CGFloat, _ r: CGFloat, _ col: RGBA) {
        guard r > 0, let g = gradient([(0, col), (0.55, col.withAlphaF(col.a * 0.4)), (1, col.withAlphaF(0))]) else { return }
        let p = CGPoint(x: x, y: y)
        c.drawRadialGradient(g, startCenter: p, startRadius: 0, endCenter: p, endRadius: r * 1.6, options: [])
    }

    private func softSpectrum() {
        for i in 0..<n {
            var sum: CGFloat = 0, w: CGFloat = 0
            for j in -3...3 {
                let k = i + j
                if k >= 0 && k < n { let q = CGFloat(4 - abs(j)); sum += smooth[k] * q; w += q }
            }
            soft[i] = sum / w
        }
    }

    // MARK: 1. Barres

    /// Le spectre en colonnes arrondies, dégradé colA → complémentaire, reflet au sol, crêtes.
    private func bars(_ c: CGContext) {
        let fl = H * 0.64
        let gap: CGFloat = 10
        let bw = (W - 240 - gap * CGFloat(n - 1)) / CGFloat(n)
        let main = CGMutablePath(), refl = CGMutablePath(), caps = CGMutablePath()
        for i in 0..<n {
            let x = 120 + CGFloat(i) * (bw + gap)
            let h = 8 + smooth[i] * H * 0.55
            addRound(main, CGRect(x: x, y: fl - h, width: bw, height: h), bw / 2)
            addRound(refl, CGRect(x: x, y: fl + 6, width: bw, height: h * 0.35), bw / 2)
            let top = fl - 8 - peaks[i] * H * 0.55
            addRound(caps, CGRect(x: x, y: top - 14, width: bw, height: 8), 4)
        }
        fillGradient(c, main, gradient([(0, colB), (1, colA)]), CGPoint(x: 0, y: fl - H * 0.55), CGPoint(x: 0, y: fl))
        fillGradient(c, refl, gradient([(0, colA.withA(90)), (1, colA.withA(0))]), CGPoint(x: 0, y: fl), CGPoint(x: 0, y: fl + H * 0.2))
        c.addPath(caps)
        c.setFill(.white)
        c.fillPath()
    }

    // MARK: 2. Cercle

    /// Les bandes en rayons autour d'un disque qui bat avec les basses.
    private func circle(_ c: CGContext) {
        let cx = W / 2, cy = H * 0.46
        let r = 150 + bass * 70 + pulse * 45
        glow(c, cx, cy, r, colA.withA(150))
        let ctr = CGPoint(x: cx, y: cy)
        c.saveGState()
        c.addEllipse(in: CGRect(x: cx - r * 0.92, y: cy - r * 0.92, width: r * 1.84, height: r * 1.84))
        c.clip()
        if let g = gradient([(0, colB.withA(220)), (1, colA.withA(230))]) {
            c.drawRadialGradient(g, startCenter: ctr, startRadius: 0, endCenter: ctr, endRadius: r, options: [.drawsAfterEndLocation])
        }
        c.restoreGState()
        c.setLineCap(.round)
        c.setLineWidth(13)
        let rays = n * 2
        for k in 0..<rays {
            let i = k < n ? k : rays - 1 - k // symétrique
            let a = CGFloat(k) / CGFloat(rays) * 2 * CGFloat.pi - CGFloat.pi / 2 + phase * 0.25
            let len = 16 + pow(smooth[i], 0.8) * 360 + kick * 50
            let ca = cos(a), sa = sin(a)
            c.setStroke(pal(CGFloat(i) / CGFloat(n)))
            c.move(to: CGPoint(x: cx + ca * (r + 18), y: cy + sa * (r + 18)))
            c.addLine(to: CGPoint(x: cx + ca * (r + 18 + len), y: cy + sa * (r + 18 + len)))
            c.strokePath()
        }
    }

    // MARK: 3. Onde

    /// Des rubans lumineux qui ondulent (une partie du spectre chacun), effilés sur les bords.
    private var waveAmpV = [CGFloat](repeating: 0, count: 6)
    private func wave(_ c: CGContext) {
        let mid = H * 0.44
        let R = waveAmpV.count
        for k in 0..<R {
            let i0 = k * n / R, i1 = (k + 1) * n / R
            var v: CGFloat = 0
            for i in i0..<i1 { v += smooth[i] }
            v /= CGFloat(i1 - i0)
            waveAmpV[k] += (v - waveAmpV[k]) * (v > waveAmpV[k] ? 0.45 : 0.12)
        }
        c.setLineCap(.round)
        c.setLineJoin(.round)
        let steps = 160
        for k in stride(from: R - 1, through: 0, by: -1) {
            let kf = CGFloat(k)
            let freq = 1.2 + kf * 0.7
            let speed = 0.7 + kf * 0.45
            let amp = H * (0.03 + sqrt(waveAmpV[k]) * (0.40 - kf * 0.035) + kick * 0.05)
            let col = pal(kf / CGFloat(R - 1))
            let path = CGMutablePath()
            for i in 0...steps {
                let u = CGFloat(i) / CGFloat(steps)
                let x = W * 0.04 + W * 0.92 * u
                // Enveloppe : nulle aux bords, pleine au milieu (forme de fuseau).
                let env = sin(CGFloat.pi * u)
                let y = mid + env * env * amp * sin(u * freq * 2 * CGFloat.pi + t * speed + phase * 0.6 + kf)
                if i == 0 { path.move(to: CGPoint(x: x, y: y)) } else { path.addLine(to: CGPoint(x: x, y: y)) }
            }
            c.addPath(path)
            c.setLineWidth(18 + waveAmpV[k] * 20)
            c.setStroke(col.withA(70))
            c.strokePath()
            c.addPath(path)
            c.setLineWidth(4 + waveAmpV[k] * 4)
            c.setStroke(col.mix(.white, 0.35).withA(235))
            c.strokePath()
        }
    }

    // MARK: 4. Collines

    /// Trois crêtes de spectre lissées, superposées, qui ondulent doucement.
    private func hills(_ c: CGContext) {
        let dark = RGBA(hex: 0x07080C)
        for l in stride(from: 2, through: 0, by: -1) {
            let lf = CGFloat(l)
            let base = H * (0.78 + lf * 0.06)
            let path = CGMutablePath()
            path.move(to: CGPoint(x: 0, y: H))
            path.addLine(to: CGPoint(x: 0, y: base))
            var px: CGFloat = 0, py = base
            for i in 0...n {
                let x = W * CGFloat(i) / CGFloat(n)
                let idx = min(n - 1, (i + l * 5) % n)
                let v = sqrt(smooth[idx]) * (1 - lf * 0.2)
                let y = base - v * H * (0.45 - lf * 0.06) - sin(phase + CGFloat(i) * 0.35 + lf) * 18
                path.addQuadCurve(to: CGPoint(x: (px + x) / 2, y: (py + y) / 2), control: CGPoint(x: px, y: py))
                px = x; py = y
            }
            path.addLine(to: CGPoint(x: W, y: py))
            path.addLine(to: CGPoint(x: W, y: H))
            path.closeSubpath()
            let top = pal(lf / 2).mix(.white, 0.15).withA(255 - lf * 40)
            let bottom = colA.mix(dark, 0.85)
            fillGradient(c, path, gradient([(0, top), (1, bottom)]), CGPoint(x: 0, y: base - H * 0.45), CGPoint(x: 0, y: H))
        }
    }

    // MARK: 5. Étoiles

    private struct Star { var x: CGFloat; var y: CGFloat; var z: CGFloat }
    private var stars: [Star] = (0..<420).map { _ in Star(x: .random(in: -1...1), y: .random(in: -1...1), z: .random(in: 0.05...1)) }
    /// Un voyage dans les étoiles, plus vite sur les basses ; les aigus les font scintiller.
    private func starfield(_ c: CGContext) {
        let cx = W / 2, cy = H / 2
        let speed = 0.004 + bass * 0.05
        let treble = (smooth[n - 8] + smooth[n - 6] + smooth[n - 4]) / 3
        c.setLineCap(.round)
        for k in 0..<stars.count {
            var s = stars[k]
            let z0 = s.z
            s.z -= speed
            if s.z <= 0.02 {
                stars[k] = Star(x: .random(in: -1...1), y: .random(in: -1...1), z: 1)
                continue
            }
            stars[k] = s
            let kk = 0.5 / s.z, k0 = 0.5 / z0
            let x = cx + s.x * W * kk, y = cy + s.y * H * kk
            let x0 = cx + s.x * W * k0, y0 = cy + s.y * H * k0
            if x < 0 || x > W || y < 0 || y > H { continue }
            let bright = clampC(0.25 + (1 - s.z) * (0.9 + treble * 0.6), 0, 1)
            let col = RGBA.white.mix(s.x > 0 ? colA : colB, 0.35).withA(bright * 255)
            c.seg(x0, y0, x, y, col, 2 + (1 - s.z) * 6)
        }
        glow(c, cx, cy, 60 + bass * 90, colA.withA(60 + bass * 120))
    }

    // MARK: 6. Anneaux

    /// Des cercles concentriques, chacun nourri par une partie du spectre, chacun avec sa propre inertie.
    private var ringV = [CGFloat](repeating: 0, count: 8)
    private var ringKick: CGFloat = 0
    private func rings(_ c: CGContext) {
        let cx = W / 2, cy = H / 2
        let groups = 8
        ringKick += (kick - ringKick) * (kick > ringKick ? 0.3 : 0.07)
        for g in 0..<groups {
            var v: CGFloat = 0
            for i in (g * n / groups)..<((g + 1) * n / groups) { v += smooth[i] }
            v /= CGFloat(n / groups)
            ringV[g] += (v - ringV[g]) * (v > ringV[g] ? 0.22 : 0.07)
            let e = ringV[g], gf = CGFloat(g)
            let r = 50 + gf * 60 + e * 130 + ringKick * (50 - gf * 4) + sin(phase * 1.3 + gf) * 8
            c.setLineWidth(5 + e * 36 + ringKick * 6)
            c.setStroke(pal(gf / CGFloat(groups - 1)).withA(90 + e * 165))
            c.strokeEllipse(in: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2))
        }
        glow(c, cx, cy, 40 + bass * 40, RGBA.white.withA(40 + bass * 160))
    }

    // MARK: 7. Lumières

    private struct LightSpot { let x: CGFloat; let y: CGFloat; let ph: CGFloat; let sp: CGFloat }
    private let lightsPos: [LightSpot] = (0..<6).map { _ in
        LightSpot(x: .random(in: 0.15...0.85), y: .random(in: 0.2...0.8), ph: .random(in: 0...6.28), sp: .random(in: 0.05...0.12))
    }
    /// De grandes taches de lumière douces qui dérivent lentement ; chacune s'allume avec une partie du spectre.
    private func lights(_ c: CGContext) {
        let cnt = lightsPos.count
        for (k, l) in lightsPos.enumerated() {
            let i0 = k * n / cnt, i1 = (k + 1) * n / cnt
            var v: CGFloat = 0
            for i in i0..<i1 { v += smooth[i] }
            v /= CGFloat(i1 - i0)
            let x = W * (l.x + 0.12 * sin(t * l.sp + l.ph))
            let y = H * (l.y + 0.10 * cos(t * l.sp * 1.3 + l.ph))
            let r = H * (0.28 + v * 0.25)
            let col = pal(CGFloat(k) / CGFloat(cnt - 1))
            guard let g = gradient([(0, col.withA(50 + v * 150)), (0.5, col.withA(20 + v * 50)), (1, col.withA(0))]) else { continue }
            let p = CGPoint(x: x, y: y)
            c.drawRadialGradient(g, startCenter: p, startRadius: 0, endCenter: p, endRadius: r, options: [])
        }
    }

    // MARK: 8. Tunnel

    /// On file dans un tunnel qui prend des virages, dont les parois sont des points lumineux qui défilent. Étincelles
    /// au battement, anneau de lumière au fond sur une basse forte ; la couleur change avec la profondeur.
    private var tunnelS: CGFloat = 0
    private var tunSm = [CGFloat](repeating: 0, count: BANDS)
    private var tunSpeed: CGFloat = 0.08
    private var tunSpin: CGFloat = 0
    private var tunSpinSpeed: CGFloat = 0.005
    private var tunPrevKick: CGFloat = 0
    private var tunSparkAcc: CGFloat = 0
    private var tunNoRing: CGFloat = 0
    /// Étincelles : anneau × 64 + colonne → éclat (0 à 1).
    private var sparks: [Int: CGFloat] = [:]
    /// Anneaux allumés : position (en profondeur) → éclat.
    private var litRings: [Int: CGFloat] = [:]
    private var tunRnd = Rng(5)
    private let rgbW = RGBA.rgb(255, 244, 220)
    private func tunnelX(_ s: CGFloat) -> CGFloat { sin(s * 0.16) * 1.5 + sin(s * 0.07) * 0.9 }
    private func tunnelY(_ s: CGFloat) -> CGFloat { cos(s * 0.12) * 0.8 + sin(s * 0.05) * 0.5 }

    private func tunnel(_ c: CGContext) {
        softSpectrum()
        for i in 0..<n { let v = soft[i]; tunSm[i] += (v - tunSm[i]) * (v > tunSm[i] ? 0.16 : 0.04) }
        let sc = W / 1280
        let target = 0.06 + bass * 0.14 + pulse * 0.05
        tunSpeed += (target - tunSpeed) * 0.05
        tunnelS += tunSpeed
        var treble: CGFloat = 0
        for i in (n * 2 / 3)..<n { treble += tunSm[i] }
        treble /= CGFloat(n - n * 2 / 3)
        tunSpinSpeed += ((0.004 + treble * 0.02) - tunSpinSpeed) * 0.03
        tunSpin += tunSpinSpeed
        let s0 = tunnelS
        let x0 = tunnelX(s0), y0 = tunnelY(s0)
        let f = 620 * sc
        let step: CGFloat = 0.5
        let first = ceil(s0 / step) * step
        let cols = 16
        let spin = tunSpin
        let margin = 60 * sc
        // Battement : des étincelles éparses, et un anneau de lumière au fond sur une basse forte.
        let beat = kick > 0.5 && tunPrevKick <= 0.5
        tunPrevKick = kick
        let firstIdx = Int((first / step).rounded())
        if beat {
            for _ in 0..<18 {
                let ring = firstIdx + 2 + tunRnd.int(22)
                sparks[ring * 64 + tunRnd.int(cols)] = 1
            }
            if bass > 0.35 { litRings[firstIdx + 26] = 1 }
        }
        // En continu aussi : des étincelles au fil de la musique (plus nombreuses quand elle donne).
        var energy: CGFloat = 0
        for i in 0..<n { energy += tunSm[i] }
        energy /= CGFloat(n)
        tunSparkAcc += (4 + energy * 22 + treble * 14) / 25
        while tunSparkAcc >= 1 {
            tunSparkAcc -= 1
            let key = (firstIdx + 2 + tunRnd.int(24)) * 64 + tunRnd.int(cols)
            sparks[key] = max(sparks[key] ?? 0, 0.55 + tunRnd.f() * 0.45)
        }
        tunNoRing += 1.0 / 25
        if litRings.isEmpty && tunNoRing > 2.5 && energy > 0.2 { litRings[firstIdx + 26] = 0.8 }
        if !litRings.isEmpty { tunNoRing = 0 }
        var ns = [Int: CGFloat](minimumCapacity: sparks.count)
        for (k, v) in sparks { let nv = v * 0.93; if nv >= 0.04 && k / 64 >= firstIdx { ns[k] = nv } }
        sparks = ns
        var nl = [Int: CGFloat](minimumCapacity: litRings.count)
        for (k, v) in litRings { let nv = v * 0.985; if nv >= 0.04 && k >= firstIdx { nl[k] = nv } }
        litRings = nl
        // Du plus lointain au plus proche.
        for k in stride(from: 29, through: 0, by: -1) {
            let sw = first + CGFloat(k) * step
            let idx = firstIdx + k
            let d = sw - s0 + 0.3
            let fog = pow(max(0, 1 - d / 15), 1.4)
            if fog < 0.02 { continue }
            let x = W / 2 + (tunnelX(sw) - x0) * f / d
            let y = H * 0.47 + (tunnelY(sw) - y0) * f / d
            let r = f / d
            let lit = litRings[idx] ?? 0
            for j in 0..<cols {
                let th = CGFloat(j) * 2 * CGFloat.pi / CGFloat(cols) + spin
                let u = abs(CGFloat(j) / CGFloat(cols) * 2 - 1)
                let band = tunSm[min(max(Int(u * 0.85 * CGFloat(n - 1)), 0), n - 1)]
                let rr = r * (1 - band * 0.08)
                let px = x + cos(th) * rr, py = y + sin(th) * rr
                if px < -margin || px > W + margin || py < -margin || py > H + margin { continue }
                let spark = sparks[idx * 64 + j] ?? 0
                let gl = max(spark, lit * 0.8)
                let sz = max(1.5, 9 / d * (0.8 + band * 0.5 + gl * 1.6)) * sc
                // La couleur glisse avec la profondeur : des bandes de teintes qui défilent vers soi.
                let col = pal(u * 0.6 + CGFloat(((idx % 12) + 12) % 12) / 12 * 0.5)
                let al = fog * (0.55 + band * 0.35)
                c.circ(px, py, sz * 2.2, col.withA(al * 60))
                c.circ(px, py, sz, col.withA(al * 235))
                if gl > 0.05 {
                    // Éclat : un grand halo à la couleur du point, puis un cœur blanc chaud.
                    c.circ(px, py, sz * 5, col.withA(fog * gl * 90))
                    c.circ(px, py, sz * 2.6, RGBA.white.mix(col, 0.35).withA(fog * gl * 150))
                    c.circ(px, py, sz * 1.1, rgbW.withA(fog * gl * 255))
                }
            }
        }
    }

    // MARK: 9. Mandala

    /// Une rosace à huit branches dont chaque pétale suit une partie du spectre ; elle respire et ondule.
    private var mandalaTurn: CGFloat = 0
    private func mandala(_ c: CGContext) {
        let tt = t
        softSpectrum()
        let cx = W / 2 + sin(tt * 0.21) * 18, cy = H * 0.46 + cos(tt * 0.17) * 12
        let sym: CGFloat = 8
        let layers = 5
        mandalaTurn += (1.0 / 25) * (0.05 + bass * 0.12)
        let breath = 1 + sin(tt * 0.6) * 0.04 + pulse * 0.06
        let steps = 240
        for l in stride(from: layers - 1, through: 0, by: -1) {
            let lf = CGFloat(l)
            let base = (70 + lf * 62) * breath
            let dir: CGFloat = l % 2 == 0 ? 1 : -0.8
            let spin = mandalaTurn * dir * (1 + lf * 0.15) + sin(tt * 0.25 + lf) * 0.12
            let twist = sin(tt * 0.33 + lf * 0.9) * 0.22
            let path = CGMutablePath()
            for i in 0...steps {
                let th = CGFloat(i) * 2 * CGFloat.pi / CGFloat(steps)
                var uu = fmodp(th * sym / (2 * CGFloat.pi), 1)
                if uu > 0.5 { uu = 1 - uu }
                uu *= 2
                let pos = clampC((uu * 0.8 + lf * 0.05) * CGFloat(n - 1), 0, CGFloat(n - 1))
                let i0 = min(Int(pos), n - 2)
                let fr = pos - CGFloat(i0)
                let band = soft[i0] * (1 - fr) + soft[i0 + 1] * fr
                let sway = sin(th * sym + tt * (0.7 + lf * 0.15) + lf) * (8 + band * 14)
                let ripple = sin(th * sym * 2 - tt * 1.1 + lf * 1.7) * (3 + band * 6)
                let swell = sin(th * 3 + tt * 0.4 + lf * 2.1) * (6 + lf * 3)
                let rr = base * (1 + band * (0.5 + lf * 0.05)) + sway + ripple + swell
                let a = th + spin + twist * (rr / 300)
                let p = CGPoint(x: cx + cos(a) * rr, y: cy + sin(a) * rr)
                if i == 0 { path.move(to: p) } else { path.addLine(to: p) }
            }
            path.closeSubpath()
            let col = pal(lf / CGFloat(layers - 1) + sin(tt * 0.2 + lf) * 0.1)
            c.addPath(path)
            c.setFill(col.withA(30 + bass * 30))
            c.fillPath()
            c.addPath(path)
            c.setLineWidth(3 + bass * 3)
            c.setStroke(col.mix(.white, 0.25).withA(200))
            c.strokePath()
        }
        glow(c, cx, cy, 36 + pulse * 26 + sin(tt * 0.8) * 6, RGBA.white.withA(80 + bass * 110))
    }

    // MARK: 10. Groovy

    /// Un soleil années 70, avec ses langues de couleur cernées d'encre qui ondulent et s'écoulent vers soi.
    /// Calculé point par point (480 × 270, sur tous les cœurs), puis agrandi.
    private var grooveZ: CGFloat = 0
    private var grooveT: CGFloat = 0
    private lazy var grooveCanvas: PixelCanvas? = PixelCanvas(w: 480, h: 270)
    private func groovy(_ c: CGContext) {
        let tau = 2 * CGFloat.pi
        grooveZ = fmodp(grooveZ + (0.22 + bass * 0.55 + pulse * 0.2) / 25, tau)
        grooveT = fmodp(grooveT + 1.0 / 25, 5 * tau) // sin(0,8 t) et sin(t) reviennent ensemble tous les 10π
        let amp = Float(0.32 + bass * 0.25 + pulse * 0.15)
        let sun = Float(0.10 + bass * 0.025 + pulse * 0.02)
        guard let cv = grooveCanvas else { background(c); return }
        let z = Float(grooveZ), tt = Float(grooveT)
        let gw = cv.w, gh = cv.h
        let pxs: Float = 2 / Float(gh)
        let palette = groovePal
        cv.render { y, row in
            let py = ((Float(y) + 0.5) / Float(gh) * 1080 - 1080 * 0.47) / 540
            for x in 0..<gw {
                let px = ((Float(x) + 0.5) / Float(gw) * 1920 - 960) / 540
                row[x] = pack(groovyPixel(px, py, z, tt, amp, sun, pxs, palette))
            }
        }
        cv.blit(to: c, CGRect(x: 0, y: 0, width: W, height: H))
    }

    // MARK: Scènes

    private func scene(_ c: CGContext, _ st: String) {
        softSpectrum()
        snd.beatAge = (kick > 0.5 && snd.kick <= 0.5) ? 0 : snd.beatAge + 1.0 / 25
        snd.t = t; snd.bass = bass; snd.pulse = pulse; snd.kick = kick
        snd.level = level; snd.hue = fmodp(hueNow, 360)
        for i in 0..<n { snd.soft[i] = soft[i] }
        let sc: VizScene?
        if let s = scenes[st] { sc = s } else {
            sc = Visualizer.makeScene(st)
            if let s = sc { scenes[st] = s }
        }
        if let sc { sc.draw(c, snd) } else { background(c); lights(c) }
    }

    private static func makeScene(_ st: String) -> VizScene? {
        switch st {
        case "synthwave": return Synthwave()
        case "disco": return Disco()
        case "memphis": return Memphis()
        case "japan_sea": return JapanSea()
        case "cutouts": return Cutouts()
        case "jellyfish": return Jellyfish()
        case "stained_glass": return GlassScene()
        case "kaleido": return KaleidoScene()
        case "lava": return LavaScene()
        case "magic_fire": return MagicFireScene()
        case "nebula": return AuroraScene()
        case "light_heart": return HeartScene()
        case "light_dance": return DanceScene()
        default: return nil
        }
    }
}

/// Couleurs de l'affiche groovy : rose, pervenche, turquoise, jaune, orange ; et l'encre des contours.
fileprivate let groovePal: [SIMD3<Float>] = [c255(232, 122, 172), c255(128, 148, 240), c255(108, 190, 180), c255(244, 190, 52), c255(226, 132, 44)]
fileprivate let grooveInk = c255(36, 26, 46)

/// Même formule que le shader GROOVY_AGSL d'Android ; contours lissés sur la largeur d'un point.
@inline(__always) fileprivate func groovyPixel(_ x: Float, _ y: Float, _ z: Float, _ t: Float, _ amp: Float, _ sun: Float,
                                               _ px: Float, _ pal: [SIMD3<Float>]) -> SIMD3<Float> {
    let r = sqrtf(x * x + y * y)
    if r < sun + px {
        let e = sstep(sun - 0.012 - px, sun - 0.012 + px, r)
        return mix3(pal[4], grooveInk, e)
    }
    let u = logf(r) - z
    let th = atan2f(y, x)
    let a1 = amp * sinf(3 * u - t * 0.8)
    let a2 = 0.18 * sinf(7 * u + 2 * th + t)
    let s = (th + a1 + a2) * 10 / twoPi + 0.35 * sinf(5 * u + 3 * th)
    let f = s - floorf(s)
    let w = 0.07 + 0.03 * (1 - min(1, r))
    let e = 1.6 * 10 / twoPi * px / r
    let edge = min(f, 1 - f)
    let inkAmt = 1 - sstep(w - e, w + e, edge)
    let k = Int(clampF(gmod(floorf(s), 5), 0, 4))
    return mix3(pal[k], grooveInk, inkAmt)
}

// MARK: - Scènes dessinées (VizScenes.kt)

/// Base : le contexte est mis à l'échelle des coordonnées de la maquette ([w] × [h]) ; au battement, l'image entière
/// avance d'un rien (comme une caméra qui encaisse le coup).
fileprivate class DrawnScene: VizScene {
    let w: CGFloat, h: CGFloat
    init(w: CGFloat, h: CGFloat) { self.w = w; self.h = h }
    var beatZoom: CGFloat { 0.014 }
    final func draw(_ c: CGContext, _ s: Snd) {
        c.saveGState()
        c.scaleBy(x: OUT_W / w, y: OUT_H / h)
        let z = 1 + beatZoom * s.hit
        c.translateBy(x: w / 2, y: h / 2)
        c.scaleBy(x: z, y: z)
        c.translateBy(x: -w / 2, y: -h / 2)
        c.setLineCap(.round)
        c.setLineJoin(.round)
        scene(c, s)
        c.restoreGState()
    }
    func scene(_ c: CGContext, _ s: Snd) {}
    func fillAll(_ c: CGContext, _ col: RGBA) {
        c.setFill(col)
        c.fill(CGRect(x: -w, y: -h, width: w * 3, height: h * 3))
    }
}

// MARK: 1. Synthwave

/// Coucher de soleil néon des années 80 : montagnes = égaliseur, grille qui défile au rythme des basses.
fileprivate final class Synthwave: DrawnScene {
    private struct St { let x: CGFloat; let y: CGFloat; let r: CGFloat; let ph: CGFloat }
    private let hor: CGFloat
    private let sunR: CGFloat
    private let stars: [St]
    private let ridges: [[CGFloat]]
    private let sky = gradient([(0, RGBA.rgb(14, 4, 34)), (0.55, RGBA.rgb(70, 16, 92)), (0.85, RGBA.rgb(170, 40, 120)), (1, RGBA.rgb(255, 110, 90))])
    private let floorG = gradient([(0, RGBA.rgb(60, 10, 70)), (0.25, RGBA.rgb(22, 4, 40)), (1, RGBA.rgb(8, 2, 18))])
    private let sunG = gradient([(0, RGBA.rgb(255, 236, 110)), (0.45, RGBA.rgb(255, 150, 80)), (1, RGBA.rgb(255, 40, 140))])
    private var phase: CGFloat = 0

    init() {
        let w: CGFloat = 2560, h: CGFloat = 1440
        let hr = h * 0.60
        hor = hr
        sunR = (h * 0.27).rounded(.towardZero)
        var rnd = Rng(4)
        var st: [St] = []
        for _ in 0..<170 {
            let x = rnd.f() * w, y = rnd.f() * hr * 0.85, r = 1 + rnd.f() * 2.2, ph = rnd.f() * 6.28
            st.append(St(x: x, y: y, r: r, ph: ph))
        }
        stars = st
        var a: [CGFloat] = [], b: [CGFloat] = []
        for _ in 0..<80 { a.append(rnd.f()) }
        for _ in 0..<80 { b.append(rnd.f()) }
        ridges = [a, b]
        super.init(w: w, h: h)
    }

    private func noise(_ arr: [CGFloat], _ x: CGFloat) -> CGFloat {
        let i = Int(x) % arr.count, j = (i + 1) % arr.count
        var f = x - CGFloat(Int(x))
        f = f * f * (3 - 2 * f)
        return arr[i] * (1 - f) + arr[j] * f
    }

    override func scene(_ c: CGContext, _ s: Snd) {
        vfill(c, sky, CGRect(x: -w, y: -h, width: w * 3, height: h + hor), 0, hor)
        vfill(c, floorG, CGRect(x: -w, y: hor, width: w * 3, height: h * 2), hor, h)
        for st in stars {
            let a = 90 + 120 * (0.5 + 0.5 * sin(s.t * 2.2 + st.ph)) * (0.6 + s.level)
            c.circ(st.x, st.y, st.r, RGBA.rgb(255, 230, 255, min(255, a)))
        }
        let r = sunR * 0.9 * (1 + s.pulse * 0.035 + s.bass * 0.02)
        let cx = w / 2, cy = hor - sunR * 0.9 * 0.62
        for k in stride(from: 14, through: 1, by: -1) {
            c.circ(cx, cy, r * (1 + CGFloat(k) * 0.06), RGBA.rgb(255, 80, 150, 6 + s.bass * 5))
        }
        c.saveGState()
        c.addEllipse(in: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2))
        c.clip()
        c.clip(to: CGRect(x: 0, y: 0, width: w, height: hor))
        if let g = sunG {
            c.drawLinearGradient(g, start: CGPoint(x: 0, y: cy - sunR), end: CGPoint(x: 0, y: cy + sunR),
                                 options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
        }
        // Bandes : on y revoit le ciel (le soleil est « découpé »).
        let sp = sunR * 0.13, off = fmodp(s.t * 0.35, 1)
        for k in -3...8 {
            let yy = -sunR * 0.25 + (CGFloat(k) + off) * sp
            let th = max(0, (yy + sunR * 0.3) / (sunR * 1.2)) * sp * 0.72
            if th > 1 { vfill(c, sky, CGRect(x: 0, y: cy + yy - th / 2, width: w, height: th), 0, hor) }
        }
        c.restoreGState()
        // Montagnes : la crête suit le spectre (graves au centre, aigus sur les côtés).
        let hs: [(CGFloat, CGFloat)] = [(0.10, 0.11), (0.045, 0.07)]
        let cols: [(RGBA, RGBA)] = [(RGBA.rgb(36, 8, 64), RGBA.rgb(90, 230, 255)), (RGBA.rgb(20, 4, 40), RGBA.rgb(255, 70, 200))]
        for layer in 0..<2 {
            var pts = [CGFloat](repeating: 0, count: 130)
            let lf = CGFloat(layer)
            for i in 0...64 {
                let x = CGFloat(i) / 64 * w
                let pos = abs(x - w / 2) / (w / 2)
                let b = s.band(pos * 0.9 + lf * 0.05)
                let nz = noise(ridges[layer], CGFloat(i) * 0.22 + lf * 7)
                let hg = h * (hs[layer].0 * (0.35 + 0.65 * nz) + hs[layer].1 * b * (1 - pos * 0.3))
                pts[i * 2] = x
                pts[i * 2 + 1] = hor - hg
            }
            c.move(to: CGPoint(x: 0, y: hor))
            for i in 0...64 { c.addLine(to: CGPoint(x: pts[i * 2], y: pts[i * 2 + 1])) }
            c.addLine(to: CGPoint(x: w, y: hor))
            c.closePath()
            c.setFill(cols[layer].0)
            c.fillPath()
            c.poly(pts, cols[layer].1.withA(60), closed: false, stroke: 16)
            c.poly(pts, cols[layer].1.withA(230), closed: false, stroke: 4)
        }
        // Grille au sol.
        phase += (0.7 + s.bass * 2.2 + s.pulse * 0.8) / 25
        let glow = 0.55 + s.kick * 0.45
        let col = RGBA.rgb(255, 60, 210)
        c.setLineCap(.butt)
        for i in -24...24 {
            let fi = CGFloat(i)
            let x1 = w / 2 + fi * w * 0.09
            let xb = x1 + (x1 - w / 2) * 1.8
            c.seg(w / 2 + fi * 6, hor, xb, h, col.withA(60 * glow), 12)
            c.seg(w / 2 + fi * 6, hor, xb, h, col.withA(200 * glow), 3)
        }
        let f = fmodp(phase, 1)
        for k in 1...25 {
            let z = CGFloat(k) - f
            if z <= 0.05 { continue }
            let y = hor + (h - hor) * (0.9 / z)
            if y > h { continue }
            let a = min(1, (y - hor) / (h * 0.12))
            c.seg(0, y, w, y, col.withA(60 * glow * a), 14)
            c.seg(0, y, w, y, col.withA(220 * glow * a), 3)
        }
        c.seg(0, hor, w, hor, RGBA.rgb(255, 180, 220, 200), 5)
        c.setLineCap(.round)
    }
}

// MARK: 3. Boule disco

fileprivate final class Disco: DrawnScene {
    private struct Spot { let y: CGFloat; let a: CGFloat; let col: Int; let size: CGFloat }
    private let spotCols = [RGBA.rgb(255, 255, 255), RGBA.rgb(255, 200, 240), RGBA.rgb(180, 230, 255), RGBA.rgb(255, 230, 160)]
    private let floorCols = [RGBA.rgb(255, 70, 170), RGBA.rgb(60, 200, 255), RGBA.rgb(255, 210, 60), RGBA.rgb(150, 90, 255), RGBA.rgb(60, 230, 150)]
    private let spots: [Spot]
    private let ballY: CGFloat
    private let ballR: CGFloat
    private var rot: CGFloat = 0
    private var sweep: CGFloat = 0

    init() {
        let w: CGFloat = 2560, h: CGFloat = 1440
        var rnd = Rng(11)
        var sp: [Spot] = []
        for _ in 0..<260 {
            let y = -1.2 + rnd.f() * 1.95, a = rnd.f() * 6.283, col = rnd.int(4), size = 0.6 + rnd.f() * 0.8
            sp.append(Spot(y: y, a: a, col: col, size: size))
        }
        spots = sp
        ballY = h * 0.20
        ballR = h * 0.115
        super.init(w: w, h: h)
    }

    override func scene(_ c: CGContext, _ s: Snd) {
        let t = s.t
        rot += (0.35 + s.bass * 0.4) / 25
        sweep += (0.5 + s.bass * 2.2 + s.hit * 1.5) / 25
        fillAll(c, RGBA.rgb(14, 10, 28))
        for k in stride(from: 10, through: 1, by: -1) {
            let rr = h * 0.9 * CGFloat(k) / 10
            c.oval(w / 2 - rr * 1.6, h * 0.45 - rr, w / 2 + rr * 1.6, h * 0.45 + rr, RGBA.rgb(60, 20, 90, 8))
        }
        let floorY = h * 0.70
        let beams: [(CGFloat, RGBA)] = [(-1, RGBA.rgb(255, 60, 180)), (1, RGBA.rgb(60, 180, 255))]
        for (side, col) in beams {
            let sx = w / 2 + side * w * 0.52
            // Les projecteurs balaient en rythme : leur course avance avec les basses.
            let tx = w / 2 + sin(sweep + side * 1.3) * w * 0.2 - side * w * 0.05
            let spread = w * (0.07 + s.bass * 0.04)
            let a = 28 + s.kick * 40
            c.poly([sx, h, tx - spread, -h * 0.1, tx + spread, -h * 0.1], col.withA(a))
            c.poly([sx, h, tx - spread * 0.4, -h * 0.1, tx + spread * 0.4, -h * 0.1], col.withA(a))
        }
        let flash = 0.55 + s.kick * 0.6 + s.bass * 0.2
        for sp in spots {
            let a = sp.a + rot
            let cc = cos(a)
            if cc < 0.05 { continue }
            let x = w / 2 + sin(a) * w * 0.62 / (0.35 + 0.65 * cc)
            let y = ballY + (sp.y + 0.6) * h * 0.55
            if y > floorY || x < -50 || x > w + 50 { continue }
            let r = (8 + 14 * (1 - cc)) * sp.size * 2
            let al = min(1, flash) * (0.35 + 0.65 * cc)
            let col = spotCols[sp.col]
            c.circ(x, y, r * 2.4, col.withA(40 * al))
            c.circ(x, y, r, col.withA(235 * al))
        }
        c.setFill(RGBA.rgb(10, 8, 20))
        c.fill(CGRect(x: -w, y: floorY, width: w * 3, height: h * 2))
        let rows = 6, cols = 10
        let edge = RGBA.rgb(30, 20, 50)
        for i in 0..<rows {
            let z0 = CGFloat(i) / CGFloat(rows), z1 = CGFloat(i + 1) / CGFloat(rows)
            let p0 = pow(z0, 1.5), p1 = pow(z1, 1.5)
            let y0 = floorY + (h - floorY) * p0, y1 = floorY + (h - floorY) * p1
            let w0 = w * (0.55 + 0.9 * p0), w1 = w * (0.55 + 0.9 * p1)
            for j in 0..<cols {
                let u0 = CGFloat(j) / CGFloat(cols) - 0.5, u1 = CGFloat(j + 1) / CGFloat(cols) - 0.5
                let b = s.band(min(1, abs(u0 + 0.05) * 1.6 + CGFloat(rows - 1 - i) / CGFloat(rows) * 0.35))
                let thr = 0.18 + 0.28 * CGFloat((i * 7 + j * 3 + Int(t * 2)) % 5) / 5
                let on = b > thr || (s.hit > 0.5 && (i + j + Int(sweep * 3)) % 3 == 0)
                let col = floorCols[(i + j + Int(t * 1.5)) % floorCols.count]
                let k = on ? 0.45 + 0.55 * b : 0.16
                let q: [CGFloat] = [w / 2 + u0 * w0, y0, w / 2 + u1 * w0, y0, w / 2 + u1 * w1, y1, w / 2 + u0 * w1, y1]
                c.poly(q, col.scaled(k))
                c.poly(q, edge, closed: true, stroke: 4)
            }
        }
        c.seg(w / 2, 0, w / 2, ballY - ballR, RGBA.rgb(120, 120, 140), 4)
        for k in stride(from: 8, through: 1, by: -1) {
            c.circ(w / 2, ballY, ballR * (1 + CGFloat(k) * 0.1), RGBA.rgb(200, 200, 255, 6 + s.kick * 10))
        }
        c.circ(w / 2, ballY, ballR, RGBA.rgb(40, 40, 60))
        let nl = 12, no = 24
        let facetEdge = RGBA.rgb(30, 30, 45)
        for i in 0..<nl {
            let th0 = -CGFloat.pi / 2 + CGFloat(i) * CGFloat.pi / CGFloat(nl)
            let th1 = th0 + CGFloat.pi / CGFloat(nl)
            let ct0 = cos(th0), st0 = sin(th0), ct1 = cos(th1), st1 = sin(th1)
            for j in 0..<no {
                let ph0 = CGFloat(j) * 2 * CGFloat.pi / CGFloat(no) + rot
                let ph1 = ph0 + 2 * CGFloat.pi / CGFloat(no)
                if cos((ph0 + ph1) / 2) <= 0 { continue }
                let s0 = sin(ph0), s1 = sin(ph1)
                let q: [CGFloat] = [w / 2 + ballR * ct0 * s0, ballY + ballR * st0,
                                    w / 2 + ballR * ct0 * s1, ballY + ballR * st0,
                                    w / 2 + ballR * ct1 * s1, ballY + ballR * st1,
                                    w / 2 + ballR * ct1 * s0, ballY + ballR * st1]
                let thm = (th0 + th1) / 2, phm = (ph0 + ph1) / 2
                let nx = cos(thm) * sin(phm), ny = sin(thm), nz = cos(thm) * cos(phm)
                let lit = max(0, -0.5 * nx - 0.6 * ny + 0.62 * nz)
                let sparkle: CGFloat = ((i * 31 + j * 17 + Int(t * 8)) % 23 == 0 && s.level > 0.2) ? 1 : 0
                let v = min(255, (70 + 160 * lit + 120 * sparkle).rounded(.towardZero))
                c.poly(q, RGBA.rgb(v, v, min(255, v + 15)))
                c.poly(q, facetEdge, closed: true, stroke: 2)
            }
        }
    }
}

// MARK: 4. Memphis

fileprivate final class Memphis: DrawnScene {
    private static let mint = RGBA.rgb(172, 228, 212), pink = RGBA.rgb(247, 150, 186), yellow = RGBA.rgb(255, 214, 74)
    private static let blue = RGBA.rgb(92, 140, 245), lilac = RGBA.rgb(190, 160, 245), coral = RGBA.rgb(255, 128, 96)
    private static let ink = RGBA.rgb(22, 20, 28)
    private static let fills = [pink, yellow, blue, lilac, coral, mint]
    /// 0 zigzag, 1 triangle, 2 rond, 3 demi, 4 plus, 5 vague, 6 confettis.
    private static let kinds = [0, 1, 2, 3, 4, 5, 6, 2]
    private struct Sh { let kind: Int; let x: CGFloat; let y: CGFloat; let size: CGFloat; let rot: CGFloat; let spin: CGFloat
                        let col: RGBA; let bp: CGFloat; let ph: CGFloat }
    private let shapes: [Sh]
    private let dots: CGPath

    init() {
        let w: CGFloat = 2560, h: CGFloat = 1440
        var rnd = Rng(33)
        let pal = [Memphis.pink, Memphis.yellow, Memphis.blue, Memphis.coral, Memphis.lilac]
        var list: [Sh] = []
        for i in 0..<20 {
            let x = 0.08 + CGFloat(i % 5) * 0.21 + (rnd.f() - 0.5) * 0.1
            let y = 0.14 + CGFloat(i / 5) * 0.24 + (rnd.f() - 0.5) * 0.1
            let size = 0.06 + rnd.f() * 0.04
            let rot = rnd.f() * 6.28
            let spin = (rnd.f() - 0.5) * 0.5
            let bp = rnd.f()
            let ph = rnd.f() * 6.28
            list.append(Sh(kind: Memphis.kinds[i % Memphis.kinds.count], x: x, y: y, size: size, rot: rot, spin: spin,
                           col: pal[(i * 2 + i / 5) % 5], bp: bp, ph: ph))
        }
        shapes = list
        // Trame de points (fixe).
        let d = CGMutablePath()
        var gy: CGFloat = 0
        while gy < h * 0.45 {
            var gx: CGFloat = 0
            while gx < w * 0.32 { d.addEllipse(in: CGRect(x: gx + 16, y: gy + 16, width: 8, height: 8)); gx += 34 }
            gy += 34
        }
        dots = d
        super.init(w: w, h: h)
    }

    private func rotp(_ pts: [CGFloat], _ cx: CGFloat, _ cy: CGFloat, _ a: CGFloat) -> [CGFloat] {
        let cc = cos(a), ss = sin(a)
        var o = [CGFloat](repeating: 0, count: pts.count)
        var i = 0
        while i + 1 < pts.count {
            let x = pts[i], y = pts[i + 1]
            o[i] = cx + x * cc - y * ss
            o[i + 1] = cy + x * ss + y * cc
            i += 2
        }
        return o
    }

    override func scene(_ c: CGContext, _ s: Snd) {
        let t = s.t
        let ink = Memphis.ink
        fillAll(c, Memphis.mint)
        c.oval(w * 0.58, -h * 0.25, w * 1.08, h * 0.6, Memphis.pink)
        c.poly([0, h * 0.78, w * 0.45, h * 0.62, w * 0.45, h * 0.72, 0, h * 0.9], Memphis.yellow)
        c.addPath(dots)
        c.setFill(ink)
        c.fillPath()
        let lw: CGFloat = 9
        for sh in shapes {
            let b = s.band(sh.bp)
            let pop = 1 + s.kick * 0.22 + b * 0.12
            let sz = sh.size * h * pop
            let cx = sh.x * w + sin(t * 0.5 + sh.ph) * 18
            let cy = sh.y * h + cos(t * 0.6 + sh.ph) * 14 - s.kick * 18
            let a = sh.rot + sh.spin * t
            switch sh.kind {
            case 0: // zigzag
                let amp = sz * (0.35 + b * 0.5)
                var pts = [CGFloat](repeating: 0, count: 14)
                for k in 0..<14 {
                    pts[k] = k % 2 == 0 ? (CGFloat(k / 2) / 6 - 0.5) * sz * 3 : ((k / 2) % 2 == 1 ? amp : -amp)
                }
                c.poly(rotp(pts, cx, cy, a), ink, closed: false, stroke: lw + 4)
            case 5: // vague
                let amp = sz * (0.2 + b * 0.45)
                var pts = [CGFloat](repeating: 0, count: 82)
                for k in 0..<82 {
                    let i = CGFloat(k / 2)
                    pts[k] = k % 2 == 0 ? (i / 40 - 0.5) * sz * 3.2 : sin(i / 40 * 4 * CGFloat.pi + t * 3) * amp
                }
                c.poly(rotp(pts, cx, cy, a), sh.col, closed: false, stroke: lw * 2)
            case 1: // triangle
                let q = rotp([0, -sz, sz * 0.9, sz * 0.6, -sz * 0.9, sz * 0.6], cx, cy, a)
                c.poly(q, sh.col)
                c.poly(q, ink, closed: true, stroke: lw)
            case 2: // rond
                c.circ(cx, cy, sz * 0.7, sh.col)
                c.setStroke(ink)
                c.setLineWidth(lw)
                c.strokeEllipse(in: CGRect(x: cx - sz * 0.7, y: cy - sz * 0.7, width: sz * 1.4, height: sz * 1.4))
                c.circ(cx, cy, sz * 0.18, ink)
            case 3: // demi-disque
                let p = CGMutablePath()
                p.move(to: CGPoint(x: cx, y: cy))
                p.addRelativeArc(center: CGPoint(x: cx, y: cy), radius: sz, startAngle: a, delta: CGFloat.pi)
                p.closeSubpath()
                c.addPath(p); c.setFill(sh.col); c.fillPath()
                c.addPath(p); c.setStroke(ink); c.setLineWidth(lw); c.strokePath()
            case 4: // plus
                for ang in [a, a + CGFloat.pi / 2] {
                    let q = rotp([-sz * 0.8, -sz * 0.18, sz * 0.8, -sz * 0.18, sz * 0.8, sz * 0.18, -sz * 0.8, sz * 0.18], cx, cy, ang)
                    c.poly(q, sh.col)
                    c.poly(q, ink, closed: true, stroke: lw)
                }
            default: // confettis
                for j in 0..<5 {
                    let jf = CGFloat(j)
                    let ang = a + jf * 1.3
                    let ox = cos(sh.ph + jf * 2.1) * sz * 1.4, oy = sin(sh.ph * 1.3 + jf * 1.7) * sz
                    let q = rotp([-sz * 0.45, -sz * 0.12, sz * 0.45, -sz * 0.12, sz * 0.45, sz * 0.12, -sz * 0.45, sz * 0.12], cx + ox, cy + oy, ang)
                    c.poly(q, Memphis.fills[j % Memphis.fills.count])
                    c.poly(q, ink, closed: true, stroke: 5)
                }
            }
        }
    }
}

// MARK: 6. Mer japonaise

fileprivate final class JapanSea: DrawnScene {
    private static let paper = RGBA.rgb(241, 232, 212), indigo = RGBA.rgb(28, 44, 96), blue = RGBA.rgb(64, 112, 172)
    private static let skyBlue = RGBA.rgb(120, 160, 205), gold = RGBA.rgb(214, 166, 64), red = RGBA.rgb(204, 52, 44)
    private static let prussian = RGBA.rgb(36, 64, 120)
    private struct Cloud { let x: CGFloat; let y: CGFloat; let w: CGFloat; let sp: CGFloat }
    private let hor: CGFloat
    private let clouds: [Cloud]
    /// Grain du papier : quelques fibres fixes.
    private let fibers: CGPath
    /// Ciel « bokashi » des estampes : bleu de Prusse en haut, fondu dans le papier vers l'horizon.
    private let sky = gradient([(0, JapanSea.prussian.withA(150)), (1, JapanSea.prussian.withA(0))])
    /// Houle lissée : suit la musique en douceur.
    private var swell: CGFloat = 0.4

    init() {
        let w: CGFloat = 2560, h: CGFloat = 1440
        hor = (h * 0.42).rounded(.towardZero)
        var rnd = Rng(7)
        var cl: [Cloud] = []
        for _ in 0..<5 {
            let x = rnd.f(), y = 0.08 + rnd.f() * 0.22, cw = 0.10 + rnd.f() * 0.12, sp = 0.004 + rnd.f() * 0.008
            cl.append(Cloud(x: x, y: y, w: cw, sp: sp))
        }
        clouds = cl
        let f = CGMutablePath()
        for _ in 0..<260 {
            let x = rnd.f() * w, y = rnd.f() * h, len = 6 + rnd.f() * 22, a = rnd.f() * 6.28
            f.move(to: CGPoint(x: x, y: y))
            f.addLine(to: CGPoint(x: x + cos(a) * len, y: y + sin(a) * len))
        }
        fibers = f
        super.init(w: w, h: h)
    }

    override func scene(_ c: CGContext, _ s: Snd) {
        let t = s.t
        let paper = JapanSea.paper, indigo = JapanSea.indigo, red = JapanSea.red, gold = JapanSea.gold
        fillAll(c, paper)
        vfill(c, sky, CGRect(x: -w, y: -h, width: w * 3, height: h + hor), 0, hor * 0.62)
        c.addPath(fibers)
        c.setLineWidth(1.6)
        c.setStroke(RGBA.rgb(160, 140, 110, 26))
        c.strokePath()
        let target = 0.4 + s.bass * 1.2 + s.pulse * 0.4
        swell += (target - swell) * (target > swell ? 0.1 : 0.027)
        let sx = w * 0.72, sy = hor - h * 0.15
        let r = h * 0.12 * (1 + (swell - 0.4) * 0.04)
        for k in stride(from: 6, through: 1, by: -1) { c.circ(sx, sy, r * (1 + CGFloat(k) * 0.08), red.withA(10)) }
        c.circ(sx, sy, r, red)
        // Mont Fuji au loin, à gauche : indigo, sommet enneigé aux pointes irrégulières.
        let fx = w * 0.2, fw = w * 0.17, fh = h * 0.16
        c.poly([fx - fw, hor + 8, fx - fw * 0.16, hor - fh, fx + fw * 0.16, hor - fh, fx + fw, hor + 8], indigo.withA(215))
        c.poly([fx - fw * 0.16, hor - fh, fx + fw * 0.16, hor - fh, fx + fw * 0.34, hor - fh * 0.62, fx + fw * 0.2, hor - fh * 0.68,
                fx + fw * 0.07, hor - fh * 0.58, fx - fw * 0.06, hor - fh * 0.7, fx - fw * 0.2, hor - fh * 0.6, fx - fw * 0.34, hor - fh * 0.62], paper)
        let cloudPath = CGMutablePath()
        for cl in clouds {
            let cx = (fmodp(cl.x + t * cl.sp, 1.3) - 0.15) * w
            for j in 0..<3 {
                let jf = CGFloat(j)
                let y = cl.y * h + jf * 22, ww = cl.w * w * (1 - jf * 0.22)
                addRound(cloudPath, CGRect(x: cx - ww / 2 + jf * 30, y: y - 7, width: ww, height: 14), 7)
            }
        }
        c.addPath(cloudPath)
        c.setFill(indigo.withA(200))
        c.fillPath()
        c.setFill(indigo)
        c.fill(CGRect(x: -w, y: hor + 6, width: w * 3, height: h * 2))
        // Vagues en écailles (seigaiha) : rangée par rangée, du loin vers le près. Dans une rangée les vagues ne se
        // chevauchent pas : on regroupe chaque anneau de toutes les vagues en un seul tracé (bien plus rapide).
        let ringCols = [indigo, paper, JapanSea.blue, paper, gold, JapanSea.skyBlue, paper, indigo]
        let rows = 17
        for k in 0...rows {
            let z = CGFloat(k + 1) / CGFloat(rows + 1)
            let zp = pow(z, 1.7)
            let yb = hor + (h - hor) * zp
            let rk = 14 + 190 * zp
            let off: CGFloat = k % 2 == 1 ? rk : 0
            let amp = (6 + 40 * z) * swell
            var x = -2 * rk + off - fmodp(t * 30 * z, 2 * rk)
            let paths = (0..<8).map { _ in CGMutablePath() }
            while x < w + 2 * rk {
                let ph = x / w * 6 - t * 1.6 + CGFloat(k) * 0.45
                let y = yb + amp * sin(ph)
                let spark = s.band(0.2 + 0.7 * (x / w))
                for i in 0..<7 {
                    let rr = rk * (1 - CGFloat(i) / 7)
                    let slot = i < 4 ? i : (i == 4 ? (spark > 0.42 ? 4 : 5) : i + 1)
                    let ctr = CGPoint(x: x, y: y)
                    paths[slot].move(to: ctr)
                    paths[slot].addRelativeArc(center: ctr, radius: rr, startAngle: CGFloat.pi, delta: CGFloat.pi)
                    paths[slot].closeSubpath()
                    if i == 0 { paths[0].addRect(CGRect(x: x - rr, y: y, width: rr * 2, height: rk * 0.12)) }
                }
                x += 2 * rk
            }
            for i in 0..<8 where !paths[i].isEmpty {
                c.addPath(paths[i])
                c.setFill(ringCols[i])
                c.fillPath()
            }
        }
        // Reflet du soleil, par-dessus les vagues : de petits traits rouges et dorés qui scintillent sous lui.
        c.setLineCap(.round)
        for i in 0..<9 {
            let z = CGFloat(i + 1) / 10
            let y = hor + 14 + (h - hor) * 0.28 * z
            let half = r * (0.35 + 0.9 * z) * (0.75 + 0.25 * sin(t * 1.3 + CGFloat(i) * 1.7))
            let col = i % 2 == 0 ? red : gold
            c.seg(sx - half, y, sx + half, y, col.withA(max(25, CGFloat(120 - i * 11))), 5 + z * 6)
        }
    }
}

// MARK: 7. Papiers découpés

fileprivate final class Cutouts: DrawnScene {
    private static let blue = RGBA.rgb(34, 62, 166), coral = RGBA.rgb(238, 108, 78), yellow = RGBA.rgb(250, 198, 56)
    private static let white = RGBA.rgb(246, 240, 228), black = RGBA.rgb(24, 22, 30), green = RGBA.rgb(36, 140, 96)
    private static let pink = RGBA.rgb(236, 150, 170)
    private struct Sh { let kind: Int; let x: CGFloat; let y: CGFloat; let size: CGFloat; let rot: CGFloat; let spin: CGFloat
                        let col: RGBA; let ph: CGFloat; let dx: CGFloat; let dy: CGFloat; let bp: CGFloat; let jit: [CGFloat]; let lobes: Int }
    private let shapes: [Sh]
    private var pts = [CGFloat](repeating: 0, count: 240)

    init() {
        let cols = [Cutouts.white, Cutouts.coral, Cutouts.yellow, Cutouts.black, Cutouts.green, Cutouts.pink]
        var rnd = Rng(21)
        var list: [Sh] = []
        for i in 0..<15 {
            let kind = (i * 2 + i / 5) % 3
            let x = 0.1 + CGFloat(i % 5) * 0.2 + (rnd.f() - 0.5) * 0.1
            let y = 0.17 + CGFloat(i / 5) * 0.33 + (rnd.f() - 0.5) * 0.12
            let size = kind == 0 ? 0.15 + rnd.f() * 0.05 : 0.1 + rnd.f() * 0.05
            let rot = rnd.f() * 6.28
            let spin = (rnd.f() - 0.5) * 0.24
            let ph = rnd.f() * 6.28
            let dx = (rnd.f() - 0.5) * 0.008
            let dy = (rnd.f() - 0.5) * 0.006
            let bp = rnd.f()
            var jit = [CGFloat]()
            for _ in 0..<160 { jit.append(rnd.f() * 2 - 1) }
            let lobes = 5 + rnd.int(4)
            list.append(Sh(kind: kind, x: x, y: y, size: size, rot: rot, spin: spin, col: cols[i % cols.count], ph: ph,
                           dx: dx, dy: dy, bp: bp, jit: jit, lobes: lobes))
        }
        shapes = list
        super.init(w: 2560, h: 1440)
    }

    override func scene(_ c: CGContext, _ s: Snd) {
        let t = s.t
        fillAll(c, Cutouts.blue)
        let x0 = w * (0.58 + 0.02 * sin(t * 0.1))
        c.setFill(Cutouts.coral)
        c.fill(CGRect(x: x0, y: -h, width: w * 2, height: h * 1.55))
        let y0 = h * (0.68 + 0.02 * sin(t * 0.13))
        c.setFill(Cutouts.yellow)
        c.fill(CGRect(x: -w, y: y0, width: w * 1.36, height: h * 2))
        for sh in shapes {
            let b = s.band(sh.bp)
            let size = sh.size * (1 + b * 0.22 + s.pulse * 0.05)
            let cx = (fmodp(sh.x + sh.dx * t, 1.1) - 0.05) * w
            let cy = (fmodp(sh.y + sh.dy * t, 1.1) - 0.05) * h
            let rot = sh.rot + sh.spin * t + sin(t * 0.8 + sh.ph) * 0.15 * (0.5 + s.bass)
            let cr = cos(rot), sr = sin(rot)
            var count = 0
            if sh.kind == 0 {
                // Algue : une feuille ondulée qui se balance avec les basses.
                let len = size * h * 2.2
                let nn = 40
                count = (nn + 1) * 4
                for k in 0...nn {
                    let u = CGFloat(k) / CGFloat(nn)
                    let sway = sin(u * 3 + t * 1.4 + sh.ph) * u * len * (0.08 + s.bass * 0.18)
                    let env = pow(max(0, sin(CGFloat.pi * min(1, u * 1.05))), 0.7)
                    var wd = size * h * 0.42 * env * (0.55 + 0.45 * abs(sin(u * CGFloat(sh.lobes) * CGFloat.pi)))
                    wd *= 1 + 0.04 * sh.jit[k]
                    let py = -u * len + len / 2
                    let a = k, bIdx = 2 * nn + 1 - k
                    let pxa = sway - wd, pxb = sway + wd
                    pts[a * 2] = cx + pxa * cr - py * sr; pts[a * 2 + 1] = cy + pxa * sr + py * cr
                    pts[bIdx * 2] = cx + pxb * cr - py * sr; pts[bIdx * 2 + 1] = cy + pxb * sr + py * cr
                }
            } else {
                let nn = 120
                count = nn * 2
                for k in 0..<nn {
                    let th = CGFloat(k) * 2 * CGFloat.pi / CGFloat(nn)
                    let f: CGFloat
                    if sh.kind == 1 { f = 0.45 + 0.55 * pow(abs(cos(th * CGFloat(sh.lobes) / 2)), 1.6) }
                    else { f = 0.75 + 0.22 * sin(th * 3 + sh.ph) + 0.12 * sin(th * CGFloat(sh.lobes) + t * 0.6) }
                    let r = size * h * (sh.kind == 1 ? 0.8 : 0.75) * f * (1 + 0.025 * sh.jit[k])
                    pts[k * 2] = cx + cos(th + rot) * r
                    pts[k * 2 + 1] = cy + sin(th + rot) * r
                }
            }
            c.move(to: CGPoint(x: pts[0], y: pts[1]))
            var i = 2
            while i + 1 < count { c.addLine(to: CGPoint(x: pts[i], y: pts[i + 1])); i += 2 }
            c.closePath()
            c.setFill(sh.col)
            c.fillPath()
        }
    }
}

// MARK: 10. Méduses

fileprivate final class Jellyfish: DrawnScene {
    private struct J { let x: CGFloat; var y: CGFloat; let r: CGFloat; let col: RGBA; let ph: CGFloat; let bp: CGFloat; let sp: CGFloat; let depth: CGFloat }
    private struct Pl { let x: CGFloat; let y: CGFloat; let ph: CGFloat }
    /// Vues de loin : nombreuses et petites, sur plusieurs plans (les lointaines plus pâles, plus lentes).
    private var jellies: [J]
    private let plank: [Pl]
    private let sea = gradient([(0, RGBA.rgb(10, 60, 110)), (1, RGBA.rgb(2, 8, 26))])

    init() {
        let jcols = [RGBA.rgb(255, 120, 220), RGBA.rgb(120, 220, 255), RGBA.rgb(190, 140, 255), RGBA.rgb(120, 255, 210)]
        var rnd = Rng(41)
        var js: [J] = []
        for _ in 0..<20 {
            let d = 0.35 + 0.65 * rnd.f()
            let x = rnd.f(), y = rnd.f() * 1.3, r = (0.03 + rnd.f() * 0.035) * d
            let col = jcols[rnd.int(4)]
            let ph = rnd.f() * 6.28, bp = rnd.f() * 0.6
            let sp = (0.012 + rnd.f() * 0.018) * (0.5 + 0.5 * d)
            js.append(J(x: x, y: y, r: r, col: col, ph: ph, bp: bp, sp: sp, depth: d))
        }
        jellies = js.sorted { $0.depth < $1.depth }
        var pl: [Pl] = []
        for _ in 0..<120 {
            let x = rnd.f(), y = rnd.f(), ph = rnd.f() * 6.28
            pl.append(Pl(x: x, y: y, ph: ph))
        }
        plank = pl
        super.init(w: 2560, h: 1440)
    }

    override func scene(_ c: CGContext, _ s: Snd) {
        let t = s.t
        vfill(c, sea, CGRect(x: -w, y: -h, width: w * 3, height: h * 3), 0, h)
        for k in 0..<6 {
            let kf = CGFloat(k)
            let x0 = w * (0.1 + kf * 0.17) + sin(t * 0.2 + kf) * w * 0.04, ww = w * 0.03
            c.poly([x0 - ww, 0, x0 + ww, 0, x0 + ww * 4 + w * 0.1, h, x0 - ww * 2 + w * 0.1, h], RGBA.rgb(150, 220, 255, 10))
        }
        for pl in plank {
            let a = 60 + 120 * max(0, sin(t * 1.5 + pl.ph * 7)) * (0.5 + s.level)
            c.circ((pl.x + 0.01 * sin(t * 0.3 + pl.ph)) * w, fmodp(pl.y - t * 0.01, 1) * h, 3, RGBA.rgb(200, 255, 240, min(255, a)))
        }
        for idx in 0..<jellies.count {
            var j = jellies[idx]
            let b = s.band(j.bp)
            let beat = 0.5 + 0.5 * sin(t * 2.4 + j.ph)
            let squeeze = beat * 0.18 + s.kick * 0.15 + b * 0.12
            j.y -= (j.sp * (0.4 + squeeze * 3)) / 25
            if j.y < -0.2 { j.y += 1.4 }
            jellies[idx] = j
            let cx = (j.x + 0.03 * sin(t * 0.4 + j.ph)) * w, cy = j.y * h
            let r = j.r * h
            let rw = r * (1 - squeeze * 0.35), rh = r * (0.75 + squeeze * 0.25)
            let glow = (0.55 + b * 0.6 + s.pulse * 0.2) * (0.45 + 0.55 * j.depth)
            let gl1 = min(1, glow)
            // Tentacules.
            let tentCol = j.col.withA(110 * gl1)
            c.setStroke(tentCol)
            c.setLineWidth(2 + 2 * j.depth)
            for k in 0..<7 {
                let kf = CGFloat(k)
                let ox = (kf / 6 - 0.5) * rw * 1.5
                for i in 0..<16 {
                    let u = CGFloat(i) / 15
                    let x = cx + ox + sin(u * 5 + t * 2.2 + kf + j.ph) * r * 0.18 * u
                    let y = cy + rh * 0.2 + u * r * (2.2 + 0.4 * sin(t + kf))
                    if i == 0 { c.move(to: CGPoint(x: x, y: y)) } else { c.addLine(to: CGPoint(x: x, y: y)) }
                }
            }
            c.strokePath()
            for k in stride(from: 6, through: 1, by: -1) {
                let rr = 1 + CGFloat(k) * 0.22
                c.oval(cx - rw * rr, cy - rh * rr, cx + rw * rr, cy + rh * 0.35 * rr, j.col.withA(8 * glow))
            }
            // Ombrelle : demi-ellipse pleine, puis son bord.
            let ell = CGAffineTransform(a: rw, b: 0, c: 0, d: rh, tx: cx, ty: cy)
            let rim = CGMutablePath()
            rim.addRelativeArc(center: .zero, radius: 1, startAngle: CGFloat.pi, delta: CGFloat.pi, transform: ell)
            let dome = CGMutablePath()
            dome.addPath(rim)
            dome.closeSubpath()
            c.addPath(dome)
            c.setFill(j.col.withA(90 * gl1))
            c.fillPath()
            c.addPath(rim)
            c.setStroke(j.col.lighter(60.0 / 255).withA(230 * (0.5 + 0.5 * j.depth)))
            c.setLineWidth(2 + 4 * j.depth)
            c.strokePath()
            c.oval(cx - rw * 0.35, cy - rh * 0.55, cx + rw * 0.35, cy - rh * 0.1, RGBA.rgb(255, 255, 255, 70 * gl1))
        }
        c.setLineWidth(3)
        c.setStroke(RGBA.rgb(200, 240, 255, 150))
        for k in 0..<18 {
            let kf = CGFloat(k)
            let bx = fmodp(kf * 0.137 + 0.02 * sin(t + kf), 1) * w
            let by = h - fmodp(t * (0.05 + CGFloat(k % 4) * 0.02) + kf * 0.31, 1.1) * h
            let br = 5 + CGFloat(k % 3) * 4
            c.strokeEllipse(in: CGRect(x: bx - br, y: by - br, width: br * 2, height: br * 2))
        }
    }
}

// MARK: - Scènes calculées point par point (VizShaders.kt)

/// Les « uniforms » des shaders d'Android.
fileprivate struct U {
    var t: Float = 0, ft: Float = 0, bass: Float = 0, pulse: Float = 0, kick: Float = 0, hue: Float = 0
    var beat: Float = 0, env: Float = 0, hi: Float = 0
    var soft = [Float](repeating: 0, count: BANDS)
    /// Spectre (0 = grave, 1 = aigu), comme `band(p)` des shaders.
    func band(_ p: Float) -> Float {
        let q = clampF(p, 0, 1) * 0.85 * Float(BANDS - 1)
        let i0 = min(Int(q), BANDS - 2)
        let fr = q - Float(i0)
        return soft[i0] * (1 - fr) + soft[i0 + 1] * fr
    }
}

/// Base : temps du « fluide » (le courant avance plus vite sur les basses, sa vitesse change en douceur), battements
/// et aigus lissés ; l'image est calculée en petit ([gw] × [gh]) puis agrandie, et [overlay] dessine par-dessus.
fileprivate class ShaderScene: VizScene {
    let canvas: PixelCanvas?
    private let flow: Float
    private var ft: Float = 0
    private var spd: Float = 0.4
    private var env: Float = 0
    private var hi: Float = 0
    private var u = U()

    init(_ gw: Int, _ gh: Int, flow: Float = 1) {
        canvas = PixelCanvas(w: gw, h: gh)
        self.flow = flow
    }

    final func draw(_ c: CGContext, _ s: Snd) {
        let bass = Float(s.bass), pulse = Float(s.pulse), kick = Float(s.kick)
        let target0 = (0.25 + bass * 1.1 + pulse * 0.4) * flow
        spd += (target0 - spd) * 0.04
        ft += spd / 25
        let target = clampF(kick * 0.8 + pulse * 0.4, 0, 1)
        env += (target - env) * (target > env ? 0.16 : 0.027)
        hi += ((Float(s.soft[33]) + Float(s.soft[40])) * 0.5 - hi) * 0.06
        u.t = Float(s.t.truncatingRemainder(dividingBy: 7200))
        u.ft = ft
        u.bass = bass; u.pulse = pulse; u.kick = kick
        u.hue = Float(s.hue)
        u.beat = Float(min(s.beatAge, 9))
        u.env = env; u.hi = hi
        for i in 0..<BANDS { u.soft[i] = clampF(Float(s.soft[i]), 0, 1) }
        if let canvas {
            render(canvas, u)
            canvas.blit(to: c, CGRect(x: 0, y: 0, width: OUT_W, height: OUT_H))
        }
        overlay(c, s, u)
    }

    func render(_ cv: PixelCanvas, _ u: U) {}
    func overlay(_ c: CGContext, _ s: Snd, _ u: U) {}
}

/// Étincelles des flammes magiques (coordonnées 1280 × 720).
fileprivate final class Embers {
    private struct E { var x: CGFloat; var y: CGFloat; let vx: CGFloat; let vy: CGFloat; var life: CGFloat }
    private var rnd = Rng(9)
    private var p: [E] = []
    func draw(_ c: CGContext, _ s: Snd) {
        let w: CGFloat = 1280, h: CGFloat = 720
        c.saveGState()
        c.scaleBy(x: OUT_W / w, y: OUT_H / h)
        let n = Int(2 + s.bass * 6 + s.kick * 10)
        for _ in 0..<max(0, n) {
            let x = rnd.f() * w, vx = (rnd.f() - 0.5) * 40, vy = -160 - rnd.f() * 160, life = 0.8 + rnd.f()
            p.append(E(x: x, y: h, vx: vx, vy: vy, life: life))
        }
        for i in 0..<p.count {
            p[i].x += p[i].vx / 25 + sin(s.t * 3 + p[i].y * 0.05) * 0.8
            p[i].y += p[i].vy / 25
            p[i].life -= 1.0 / 25
        }
        p.removeAll { $0.life <= 0 || $0.y < -10 }
        for e in p { c.circ(e.x, e.y, 2.5, RGBA.rgb(200, 160, 255, 230 * min(1, e.life))) }
        c.restoreGState()
    }
}

// MARK: Vitrail

fileprivate struct GRing { let r: Float; let cnt: Float; let sp: Float; let off: Float; let ri: Int }
fileprivate let glassRings: [GRing] = [
    GRing(r: 0.17, cnt: 8, sp: 0.05, off: 0, ri: 1), GRing(r: 0.33, cnt: 8, sp: -0.04, off: 0.5, ri: 2),
    GRing(r: 0.47, cnt: 16, sp: 0.03, off: 0, ri: 3), GRing(r: 0.63, cnt: 16, sp: -0.025, off: 0.5, ri: 4),
    GRing(r: 0.80, cnt: 24, sp: 0.02, off: 0, ri: 5),
]
/// Couleur d'un morceau de verre : anneau × 2 + parité.
fileprivate let glassCols: [SIMD3<Float>] = [
    c255(240, 200, 80), c255(240, 200, 80),
    c255(196, 22, 52), c255(236, 156, 24),
    c255(24, 64, 178), c255(22, 156, 176),
    c255(12, 136, 84), c255(126, 40, 158),
    c255(210, 70, 20), c255(24, 64, 178),
    c255(126, 40, 158), c255(236, 156, 24),
]
fileprivate struct GlassU { var ft: Float; var env: Float; var bass: Float; var hi: Float; var bands: [Float] }

/// Rosace (coordonnées où son rayon vaut 1).
fileprivate func glassPane(_ x: Float, _ y: Float, _ g: GlassU, _ flash: Float) -> SIMD3<Float> {
    let r = sqrtf(x * x + y * y)
    if r > 0.965 { return SIMD3<Float>(repeating: 0) }
    if r > 0.93 { return c255(22, 18, 26) }
    var d1 = r, d2: Float = 9, idRi = 0, idJ: Float = 0
    let ang = atan2f(y, x)
    for ring in glassRings {
        let rot = g.ft * ring.sp * 3
        let j0 = floorf((ang - rot) / twoPi * ring.cnt - ring.off + 0.5)
        for k in -1...1 {
            let j = j0 + Float(k)
            let a = (j + ring.off) * twoPi / ring.cnt + rot
            let dx = x - ring.r * cosf(a), dy = y - ring.r * sinf(a)
            let dd = sqrtf(dx * dx + dy * dy)
            if dd < d1 { d2 = d1; d1 = dd; idRi = ring.ri; idJ = gmod(j, ring.cnt) } else if dd < d2 { d2 = dd }
        }
    }
    let edge = d2 - d1
    if edge < 0.018 {
        // Plomb entre deux morceaux.
        let e = edge / 0.018
        return c255(20 + 30 * e, 18 + 26 * e, 24 + 30 * e)
    }
    let jm = min(3, max(0, Int(clampF(gmod(idJ, 4), 0, 3))))
    let par = min(1, max(0, Int(clampF(gmod(idJ, 2), 0, 1))))
    var lum = 0.35 + 2 * g.bands[idRi * 4 + jm]
    // Lumière qui enfle avec la musique et ondule doucement du centre vers le bord.
    lum += g.env * (0.5 + 0.5 * sinf(r * 10 - g.ft * 4))
    var k = lum * flash * (1.05 - 0.45 * min(1, d1 / 0.16))
    let qx = x * 300, qy = y * 300
    k *= 0.85 + 0.15 * sinf(qx * 0.21 + qy * 0.17) * sinf(qy * 0.13 - qx * 0.07)
    let col = glassCols[idRi * 2 + par]
    let lit: SIMD3<Float> = col * (k * 1.15) + SIMD3<Float>(repeating: 0.18 * max(0, k - 1)) + col * 0.08
    return lit * 1.15
}

/// Lumière des anneaux vue dans la direction [ang] (pour les faisceaux) : (couleur, modulation des grands faisceaux).
fileprivate func glassBeam(_ ang: Float, _ g: GlassU) -> (SIMD3<Float>, Float) {
    var L = c255(240, 200, 80) * 0.6
    for (i, ring) in glassRings.enumerated() {
        let xx = (ang - g.ft * ring.sp * 3) / twoPi * ring.cnt - ring.off + 0.5
        let j = gmod(floorf(xx), ring.cnt)
        let gap = sstep(0.5, 0.38, abs(fractf(xx) - 0.5))
        let jm = min(3, max(0, Int(clampF(gmod(j, 4), 0, 3))))
        let par = min(1, max(0, Int(clampF(gmod(j, 2), 0, 1))))
        let lum = 0.3 + 2.2 * g.bands[ring.ri * 4 + jm]
        L += glassCols[ring.ri * 2 + par] * (lum * gap * (i == 4 ? 1.3 : 1))
    }
    L *= 0.2
    let m1 = 0.5 + 0.5 * sinf(ang * 5 + g.ft * 0.6)
    let s9 = max(0, sinf(ang * 9 - g.ft))
    let m = 0.25 + 0.75 * m1 * m1 + 0.5 * (s9 * s9 * s9 * s9) * (0.4 + g.hi * 2)
    return (L, m)
}

/// Vitrail : rosace éclairée par derrière, dont chaque morceau s'allume avec sa partie de la musique, et qui projette
/// de grands faisceaux colorés dans une pièce brumeuse. Les poussières sont dessinées par-dessus en Core Graphics.
fileprivate final class GlassScene: ShaderScene {
    private struct Dust { let x: Float; let y: Float; let h: Float }
    private let dust: [Dust]
    private var g = GlassU(ft: 0, env: 0, bass: 0, hi: 0, bands: [Float](repeating: 0, count: 24))

    init() {
        var rnd = Rng(17)
        var d: [Dust] = []
        for _ in 0..<500 {
            let x = Float(rnd.f()) * 3.56 - 1.78, y = Float(rnd.f()) * 2 - 1, h = Float(rnd.f())
            d.append(Dust(x: x, y: y, h: h))
        }
        dust = d
        super.init(320, 180)
    }

    override func render(_ cv: PixelCanvas, _ u: U) {
        var bands = [Float](repeating: 0, count: 24)
        for ri in 0..<6 { for j in 0..<4 { bands[ri * 4 + j] = u.band(Float(ri) / 5 * 0.9 + Float(j) * 0.03) } }
        g = GlassU(ft: u.ft, env: u.env, bass: u.bass, hi: u.hi, bands: bands)
        let gu = g
        let gw = cv.w, gh = cv.h
        cv.render { y, row in
            let py = ((Float(y) + 0.5) / Float(gh) * 1080 - 540) / 540
            for x in 0..<gw {
                let px = ((Float(x) + 0.5) / Float(gw) * 1920 - 960) / 540
                row[x] = pack(glassPixel(px, py, gu))
            }
        }
    }

    override func overlay(_ c: CGContext, _ s: Snd, _ u: U) {
        // Poussières qui scintillent dans la lumière, et montent doucement.
        let gain = 0.3 + u.bass * 0.9 + 1.3 * u.env
        c.saveGState()
        c.setBlendMode(.plusLighter)
        for d in dust {
            let py = gmod(d.y + 1 - u.t * (3.0 / 90.0), 2) - 1
            let px = d.x
            let r = sqrtf(px * px + py * py)
            if r < 0.62 { continue }
            let (L, m) = glassBeam(atan2f(py, px), g)
            let fall = expf(-(r - 0.62) * 1.1) * (0.62 / r)
            let lm = L * (m * gain * fall)
            let inten = min(1, (lm.x + lm.y + lm.z) * 0.8)
            let tw = 0.5 + 0.5 * sinf(u.t * 3 + d.h * 60)
            let a = CGFloat(inten * tw)
            if a < 0.02 { continue }
            c.circ(CGFloat(960 + px * 540), CGFloat(540 + py * 540), 1.6, RGBA(1, 0.95, 0.85, a))
        }
        c.restoreGState()
    }
}

fileprivate func glassPixel(_ x: Float, _ y: Float, _ g: GlassU) -> SIMD3<Float> {
    let r = sqrtf(x * x + y * y)
    let flash = 0.85 + g.env * 0.6 + g.bass * 0.25
    let W: Float = 0.62 // rayon de la rosace
    if r < W * 0.965 { return glassPane(x / W, y / W, g, flash) }
    if r < W { return c255(22, 18, 26) } // cerclage sombre
    let (L, m) = glassBeam(atan2f(y, x), g)
    let gain = 0.3 + g.bass * 0.9 + 1.3 * g.env
    let d = r - W
    let fall = expf(-d * 1.1) * (W / r)
    // Brume : la lumière accroche une fumée qui dérive.
    let haze = 0.65 + 0.7 * fbm(x * 2.2 + g.ft * 0.05, y * 2.2 - g.ft * 0.03)
    var c = c255(10, 8, 16) + L * (m * gain * fall * haze * 1.5)
    c += L * (expf(-d * 9) * 0.55 * flash) // halo autour du verre
    return c
}

// MARK: Kaléidoscope

fileprivate let col8: [SIMD3<Float>] = [
    c255(255, 90, 120), c255(255, 200, 60), c255(70, 190, 255), c255(140, 255, 170),
    c255(190, 110, 255), SIMD3<Float>(repeating: 1), c255(255, 140, 60), c255(80, 255, 230),
]

/// Kaléidoscope : perles de verre translucides recomposées en rosace à 8 branches.
fileprivate final class KaleidoScene: ShaderScene {
    private struct Bead { let orb: Float; let sp: Float; let ph: Float; let h4: Float; let h5: Float }
    private let beads: [Bead]

    init() {
        var b: [Bead] = []
        for i in 0..<22 {
            let fi = Float(i)
            b.append(Bead(orb: 0.08 + 1.67 * h2(fi, 1), sp: -0.35 + 0.7 * h2(fi, 2), ph: 6.28 * h2(fi, 3), h4: h2(fi, 4), h5: h2(fi, 5)))
        }
        beads = b
        super.init(384, 216)
    }

    override func render(_ cv: PixelCanvas, _ u: U) {
        let wedge: Float = Float.pi / 8
        var bx = [Float](repeating: 0, count: 22)
        var by = [Float](repeating: 0, count: 22)
        var br = [Float](repeating: 0, count: 22)
        for i in 0..<22 {
            let b = beads[i]
            br[i] = (0.06 + 0.14 * b.h4) * (1 + u.band(b.h5) * 0.6)
            let aa = b.ph + u.t * b.sp
            bx[i] = b.orb + 0.22 * sinf(aa * 0.7)
            by[i] = (0.5 + 0.5 * sinf(aa)) * wedge * b.orb
        }
        let bxs = bx, bys = by, brs = br, cols = col8
        let scaleR = 1 - u.bass * 0.08 - u.pulse * 0.05 - 0.06 * expf(-u.beat * 6)
        let rot = u.t * 0.12
        let ringR = u.beat * 1.6, ringK = expf(-u.beat * 1.5) * 0.35
        let flashCol = SIMD3<Float>(1, 0.95, 0.9)
        let gw = cv.w, gh = cv.h
        cv.render { y, row in
            let py = ((Float(y) + 0.5) / Float(gh) * 1080 - 540) / 540
            for x in 0..<gw {
                let px = ((Float(x) + 0.5) / Float(gw) * 1920 - 960) / 540
                let r = sqrtf(px * px + py * py) * scaleR
                var a = gmod(atan2f(py, px) + rot, 2 * wedge)
                if a > wedge { a = 2 * wedge - a }
                let uu = r * cosf(a), vv = r * sinf(a)
                var c = c255(18 + 30 * r, 10 + 12 * r, 40 + 40 * r)
                for i in 0..<22 {
                    let dx = uu - bxs[i], dy = vv - bys[i]
                    let b = brs[i]
                    let lim = b + 0.012
                    let d2 = dx * dx + dy * dy
                    if d2 < lim * lim {
                        let dd = sqrtf(d2)
                        let edge = clampF((b - dd) / 0.012, 0, 1)
                        let k = 0.65 + 0.45 * sqrtf(max(0, 1 - dd / b))
                        let hx = dx + b * 0.35, hy = dy + b * 0.35
                        let hl = max(0, 1 - sqrtf(hx * hx + hy * hy) / (b * 0.35)) * 0.6
                        let rim: Float = dd > b * 0.88 ? 1 : 0
                        let gcol: SIMD3<Float> = cols[i] * (k * (1 - 0.6 * rim)) + SIMD3<Float>(repeating: hl)
                        c = mix3(c, gcol, edge * 0.62)
                    }
                }
                let q = (r - ringR) / 0.05
                c += flashCol * (expf(-q * q) * ringK)
                row[x] = pack(c)
            }
        }
    }
}

// MARK: Lampe à lave

/// Lampe à lave : bulles de cire qui montent, fusionnent et gonflent avec la musique.
fileprivate final class LavaScene: ShaderScene {
    private struct Blob { let bx: Float; let ax: Float; let sp: Float; let ph: Float; let h5: Float; let h6: Float }
    private let blobs: [Blob]

    init() {
        let W: Float = 1920.0 / 1080.0
        var b: [Blob] = []
        for i in 0..<8 {
            let fi = Float(i)
            b.append(Blob(bx: (0.1 + 0.8 * h2(fi, 1)) * W, ax: (0.03 + 0.05 * h2(fi, 2)) * W, sp: 0.07 + 0.08 * h2(fi, 3),
                          ph: 6.28 * h2(fi, 4), h5: h2(fi, 5), h6: h2(fi, 6)))
        }
        blobs = b
        super.init(320, 180)
    }

    override func render(_ cv: PixelCanvas, _ u: U) {
        var cx = [Float](repeating: 0, count: 8)
        var cy = [Float](repeating: 0, count: 8)
        var r2 = [Float](repeating: 0, count: 8)
        for i in 0..<8 {
            let b = blobs[i]
            cx[i] = b.bx + b.ax * sinf(u.t * 0.7 + b.ph * 1.3)
            cy[i] = 0.5 - 0.46 * sinf(u.t * b.sp * 3.77 + b.ph)
            let r = (0.10 + 0.09 * b.h5) * 0.62 * (1 + u.band(b.h6) * 0.35 + u.pulse * 0.08)
            r2[i] = r * r
        }
        let cxs = cx, cys = cy, r2s = r2
        let gw = cv.w, gh = cv.h
        cv.render { y, row in
            let yy = (Float(y) + 0.5) / Float(gh)
            let q0 = 0.045 / max(0.012, 1.02 - yy)
            let fBase = q0 * q0
            let bgt = powf(yy, 1.6)
            let bg = c255(40 + 120 * bgt, 12 + 20 * bgt, 70 - 10 * bgt)
            for x in 0..<gw {
                let fx = (Float(x) + 0.5) / Float(gw) * 1920
                let ux = fx / 1080
                var f = fBase
                for i in 0..<8 {
                    let dx = ux - cxs[i], dy = yy - cys[i]
                    f += r2s[i] / (dx * dx + dy * dy + 0.0001)
                }
                let gq = clampF((f - 0.55) / 0.45, 0, 1)
                let base = bg + c255(120, 30, 10) * (gq * gq * 0.35)
                let a = clampF((f - 0.93) / 0.14, 0, 1)
                let k = powf(max(0, 1 - 1 / max(f, 1)), 0.8) * 0.75 + yy * 0.25
                let wax = c255(228 + 27 * k, 62 + 118 * k, 48 + 22 * k)
                var col = mix3(base, wax, a)
                let vx = abs(fx / 1920 - 0.5) * 2
                col *= 1 - 0.45 * vx * vx * vx
                row[x] = pack(col)
            }
        }
    }
}

// MARK: Flammes magiques

@inline(__always) fileprivate func magicRamp(_ f0: Float) -> SIMD3<Float> {
    let f = clampF(f0, 0, 1)
    if f < 0.12 { return c255(50, 0, 110) * (f / 0.12) }
    if f < 0.35 { return mix3(c255(50, 0, 110), c255(150, 30, 220), (f - 0.12) / 0.23) }
    if f < 0.6 { return mix3(c255(150, 30, 220), c255(240, 80, 210), (f - 0.35) / 0.25) }
    if f < 0.82 { return mix3(c255(240, 80, 210), c255(120, 220, 255), (f - 0.6) / 0.22) }
    return mix3(c255(120, 220, 255), c255(240, 250, 255), (f - 0.82) / 0.18)
}

/// Un mur de flammes violettes et bleues dont chaque endroit monte avec sa partie du spectre ; teintes tournées
/// selon la palette vivante ; étincelles par-dessus.
fileprivate final class MagicFireScene: ShaderScene {
    private let embers = Embers()
    init() { super.init(320, 180) }

    override func render(_ cv: PixelCanvas, _ u: U) {
        let gw = cv.w, gh = cv.h
        var hc = [Float](repeating: 0, count: gw)
        let beatK = 0.1 * expf(-u.beat * 4)
        for x in 0..<gw {
            let xx = (Float(x) + 0.5) / Float(gw)
            hc[x] = 0.16 + 0.6 * u.band(xx) + u.pulse * 0.06 + beatK
        }
        let hs = hc, t = u.t, hue = u.hue
        cv.render { y, row in
            let v = 1 - (Float(y) + 0.5) / Float(gh)
            let bg = c255(8 + 10 * v, 4, 18 + 20 * (1 - v))
            for x in 0..<gw {
                let h = hs[x]
                if v > h * 1.6 { row[x] = pack(bg); continue }
                let xx = (Float(x) + 0.5) / Float(gw)
                let n = fbm(xx * 22, v * 3.2 - t * 3)
                let n2 = fbm(xx * 7 + 10, v * 2 - t * 1.6)
                let tongue = 0.5 + 0.5 * sinf(xx * 70 + (n2 - 0.5) * 8)
                let f = max(0, (1 - v / (h * (0.75 + 0.5 * tongue))) + (n - 0.5) * 0.8)
                let fc = clampF(f, 0, 1)
                let sh = hue / 360 - 0.75 + xx * 0.15
                let hot = max(0, f - 0.8)
                let tinted = hsv3(sh + f * 0.3, 0.85 * (1 - fc * fc * fc), min(1, f * 1.7)) + SIMD3<Float>(repeating: hot * hot * 3)
                let col = mix3(magicRamp(f), tinted, 0.75)
                row[x] = pack(mix3(bg, col, min(1, f * 4)))
            }
        }
    }

    override func overlay(_ c: CGContext, _ s: Snd, _ u: U) { embers.draw(c, s) }
}

// MARK: Aurore boréale (« nebula »)

/// Trois rideaux de lumière, verts en bas et violets en haut, qui ondulent au-dessus de montagnes sombres sous un ciel
/// étoilé ; ils montent et brillent avec la musique, une vague de lumière court le long des rideaux au battement.
/// Tout ce qui ne dépend que de la colonne (ondulation, rayons, crête des montagnes) est calculé une fois par colonne ;
/// les étoiles (un point de 3 × 3 dans le shader) sont dessinées par-dessus.
fileprivate final class AuroraScene: ShaderScene {
    private struct Star { let x: CGFloat; let y: CGFloat; let h: Float; let wgt: Float }
    private let stars: [Star]

    init() {
        var rnd = Rng(23)
        var st: [Star] = []
        for _ in 0..<580 {
            let x = (rnd.f() * 640).rounded(.down) * 3, y = (rnd.f() * 360).rounded(.down) * 3, h = Float(rnd.f())
            let wgt = sstep(0.25, 0.6, Float(1 - y / 1080))
            if wgt > 0.01 { st.append(Star(x: x, y: y, h: h, wgt: wgt)) }
        }
        stars = st
        super.init(384, 216)
    }

    override func render(_ cv: PixelCanvas, _ u: U) {
        let gw = cv.w, gh = cv.h
        let ft = u.ft
        let kc = 0.45 + u.pulse * 0.55 + 0.25 * u.band(0.5)
        var hgt = [Float](repeating: 0, count: 3)
        var ca = [SIMD3<Float>](repeating: SIMD3<Float>(repeating: 0), count: 3)
        var cb = ca
        for i in 0..<3 {
            let fi = Float(i)
            hgt[i] = 0.16 + 0.22 * u.band(0.08 + fi * 0.28) + u.bass * 0.10
            let hh = 0.36 + (u.hue / 360 - 0.5) * 0.08 - fi * 0.03
            ca[i] = hsv3(hh, 0.85, 1)
            cb[i] = hsv3(hh + 0.42, 0.65, 1)
        }
        // Par colonne : hauteur du rideau, intensité (rayons × vague), crête des montagnes.
        var y0s = [Float](repeating: 0, count: gw * 3)
        var ks = [Float](repeating: 0, count: gw * 3)
        var mts = [Float](repeating: 0, count: gw)
        for x in 0..<gw {
            let X = (Float(x) + 0.5) / Float(gw) * 1920 / 1080
            for i in 0..<3 {
                let fi = Float(i)
                let wav = fbm(X * (0.8 + fi * 0.35) + ft * 0.06 * (1 + fi * 0.5) + fi * 7, ft * 0.07 + fi * 3)
                y0s[x * 3 + i] = 0.36 + fi * 0.11 + (wav - 0.5) * 0.34 + 0.035 * sinf(X * 3 + ft * 0.5 + fi * 2)
                let rays = powf(0.35 + 0.65 * fbm(X * 26 + wav * 7 + fi * 11, ft * 0.8 + fi * 5), 1.7)
                let rq = fractf(X * 0.22 - ft * 0.12 - fi * 0.31) * 5 - 2.5
                let run = expf(-rq * rq * 2)
                ks[x * 3 + i] = rays * (kc + 0.9 * u.env * run)
            }
            mts[x] = 0.15 + 0.07 * fbm(X * 1.6, 3) + 0.025 * fbm(X * 7, 1)
        }
        let Y0 = y0s, K = ks, M = mts, HG = hgt, CA = ca, CB = cb
        let top = SIMD3<Float>(0.02, 0.05, 0.10), bottom = SIMD3<Float>(0.0, 0.01, 0.035), ground = SIMD3<Float>(0.008, 0.012, 0.025)
        cv.render { y, row in
            let Y = 1 - (Float(y) + 0.5) / Float(gh)
            let sky = mix3(top, bottom, Y)
            for x in 0..<gw {
                var col = sky
                for i in 0..<3 {
                    let d = Y - Y0[x * 3 + i]
                    let h = HG[i]
                    let curtain = d < 0 ? expf(d * 70) : expf(-d / h)
                    let k = curtain * K[x * 3 + i]
                    let c = mix3(CA[i], CB[i], sstep(0, h * 1.4, d))
                    col += c * (k * 0.85)
                }
                if Y < M[x] { col = ground + col * 0.06 }
                row[x] = pack(col)
            }
        }
    }

    override func overlay(_ c: CGContext, _ s: Snd, _ u: U) {
        c.saveGState()
        c.setBlendMode(.plusLighter)
        for st in stars {
            let a = 0.55 * (0.5 + 0.5 * sinf(u.t * 1.5 + st.h * 40)) * st.wgt
            c.setFill(RGBA(1, 1, 1, CGFloat(a)))
            c.fill(CGRect(x: st.x, y: st.y, width: 3, height: 3))
        }
        c.restoreGState()
    }
}

// MARK: Cœur lumineux et lumières dansantes

/// Couleur des nuages de lumière : deux teintes de la palette vivante, chaud sur les basses, froid sur les aigus.
fileprivate struct LightCol {
    let c1: SIMD3<Float>, c2: SIMD3<Float>, bright: Float
    init(_ u: U) {
        let warm = (u.band(0.05) + u.band(0.15) + u.band(0.25)) / 3
        let cool = (u.band(0.6) + u.band(0.75) + u.band(0.9)) / 3
        bright = 0.75 + u.pulse * 0.5 + 0.35 * expf(-u.beat * 5)
        c1 = hsv3((u.hue + (warm - cool) * 40) / 360, 0.85, 1) * 0.784
        c2 = hsv3((u.hue + 75 + (cool - warm) * 40) / 360, 0.8, 1) * 0.784
    }
    @inline(__always) func color(_ mixk: Float, _ dens: Float, _ bg: SIMD3<Float>) -> SIMD3<Float> {
        let k = dens * bright * 1.45
        let wht = max(0, k - 1.1) * 0.35
        // Halo : la lumière déborde un peu autour des zones denses.
        let base = mix3(c1, c2, mixk) * (min(k, 1.3) + 0.25 * sqrtf(max(0, dens)))
        return bg + base + SIMD3<Float>(repeating: wht)
    }
}

/// Cœur lumineux : une étoile de lumière qui pulse sur les basses, entourée de volutes qui tournent.
fileprivate final class HeartScene: ShaderScene {
    init() { super.init(288, 162, flow: 1.2) }

    override func render(_ cv: PixelCanvas, _ u: U) {
        let lc = LightCol(u)
        let ft = u.ft
        let cphi = cosf(ft * 0.25), sphi = sinf(ft * 0.25)
        let coreR = 0.12 + u.bass * 0.08 + u.pulse * 0.05
        let bg = c255(4, 4, 12)
        let gw = cv.w, gh = cv.h
        cv.render { y, row in
            let yy = ((Float(y) + 0.5) / Float(gh) * 1080 - 540) / 1080
            for x in 0..<gw {
                let xx = ((Float(x) + 0.5) / Float(gw) * 1920 - 960) / 1080
                let r = sqrtf(xx * xx + yy * yy)
                // cos/sin(angle + ft·0,25) sans atan.
                let ca: Float, sa: Float
                if r > 1e-6 { ca = (xx * cphi - yy * sphi) / r; sa = (yy * cphi + xx * sphi) / r } else { ca = cphi; sa = sphi }
                let qx = fbm(ca * 1.4 + r * 2 + ft * 0.3, sa * 1.4 + r * 3 - ft * 0.6)
                let qy = fbm(ca * 1.4 - r * 2 + 5.2, sa * 1.4 + r * 3 + 1.3 - ft * 0.5)
                let f = fbm(ca * 1.2 + qx * 2.2 + r * 2 - ft * 0.7, sa * 1.2 + qy * 2.2)
                let cq = max(0, 1 - r / coreR)
                let dens = max(0, f * 1.8 - 0.45) * 1.3 * max(0, 1 - r * 1.25) + cq * cq * 1.4
                row[x] = pack(lc.color(clampF(r * 2.2 + qx * 0.5, 0, 1), dens, bg))
            }
        }
    }
}

@inline(__always) fileprivate func swirl(_ x: Float, _ y: Float, _ cx: Float, _ cy: Float, _ amt: Float, _ rad: Float) -> (Float, Float) {
    let dx = x - cx, dy = y - cy
    let k = amt * expf(-(dx * dx + dy * dy) / rad)
    let cs = cosf(k), sn = sinf(k)
    return (cx + dx * cs - dy * sn, cy + dx * sn + dy * cs)
}

/// Lumières dansantes : des voiles de lumière colorée qui ondulent sur tout l'écran, comme un fluide ; deux
/// tourbillons qui se promènent tournent plus vite avec les battements et les aigus.
fileprivate final class DanceScene: ShaderScene {
    init() { super.init(256, 144, flow: 1.5) }

    override func render(_ cv: PixelCanvas, _ u: U) {
        let t = u.t, ft = u.ft, env = u.env, hue = u.hue
        let c1x = 0.6 * sinf(t * 0.13 + 1), c1y = 0.32 * sinf(t * 0.17 + 2)
        let c2x = 0.55 * sinf(t * 0.11 + 4), c2y = 0.3 * cosf(t * 0.19)
        let a1 = 2.4 * env, a2 = 1.2 * u.hi + 0.8 * env
        let gw = cv.w, gh = cv.h
        cv.render { y, row in
            let yy = ((Float(y) + 0.5) / Float(gh) * 1080 - 540) / 1080
            for x in 0..<gw {
                let xx = ((Float(x) + 0.5) / Float(gw) * 1920 - 960) / 1080
                let p1 = swirl(xx, yy, c1x, c1y, a1, 0.07)
                let p = swirl(p1.0, p1.1, c2x, c2y, a2, 0.10)
                let sx = p.0 * 1.3, sy = p.1 * 1.3
                let qx = fbm(sx + ft * 0.12, sy - ft * 0.08)
                let qy = fbm(sx + 5.2 - ft * 0.1, sy + 1.3 + ft * 0.07)
                let rx = fbm(sx + 3.5 * qx + 1.7 + ft * 0.15, sy + 3.5 * qy + 9.2)
                let ry = fbm(sx + 3.5 * qx + 8.3, sy + 3.5 * qy + 2.8 - ft * 0.12)
                let f = fbm(sx + 3.5 * rx, sy + 3.5 * ry)
                let dx = xx - c1x, dy = yy - c1y
                let local = 0.3 * env * expf(-(dx * dx + dy * dy) / 0.08)
                let bright = 0.8 + 0.45 * env + local
                let k = sstep(0.18, 0.68, f)
                var c = hsv3(hue / 360 + f * 0.55 + rx * 0.3, 0.7, 0.22 + 0.9 * powf(k, 1.1) * bright)
                let wk = max(0, k - 0.7)
                c += SIMD3<Float>(repeating: wk * wk * 2 * bright)
                row[x] = pack(c)
            }
        }
    }
}
