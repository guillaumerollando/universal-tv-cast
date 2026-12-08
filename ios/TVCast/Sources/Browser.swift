import SwiftUI
import WebKit
import TVCastKit

/// Une vidéo repérée dans la page.
struct FoundVideo: Identifiable, Hashable {
    let url: String
    var duration: Double
    let hls: Bool
    var id: String { url }
}

/// Le navigateur : WebKit, script de repérage des vidéos (le même qu'Android, voir tools/ios_resources.py),
/// bloqueur de pubs, fenêtres surgissantes refusées.
@MainActor
final class BrowserModel: NSObject, ObservableObject, WKScriptMessageHandler, WKNavigationDelegate, WKUIDelegate {
    @Published var videos: [FoundVideo] = []
    @Published var address = ""
    @Published var title = ""
    @Published var loading = false
    @Published var canGoBack = false
    @Published var canGoForward = false
    @Published var drm = false
    @Published var popupBlocked = false
    @Published var started = false
    var pageImage: String?
    /// Pistes de sous-titres de la page (<track>) : adresse, nom, langue.
    var tracks: [(url: String, label: String, lang: String)] = []

    let webView: WKWebView

    override init() {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.websiteDataStore = .default()
        let ucc = WKUserContentController()
        if let u = Bundle.main.url(forResource: "sniffer", withExtension: "js"), let js = try? String(contentsOf: u, encoding: .utf8) {
            ucc.addUserScript(WKUserScript(source: js, injectionTime: .atDocumentStart, forMainFrameOnly: false))
        }
        config.userContentController = ucc
        webView = WKWebView(frame: .zero, configuration: config)
        super.init()
        ucc.add(WeakHandler(self), name: "tvcast")
        webView.navigationDelegate = self
        webView.uiDelegate = self
        webView.allowsBackForwardNavigationGestures = true
        AdBlocker.apply(to: ucc)
    }

    /// Adresse tapée : un site (« exemple.fr ») ou une recherche (DuckDuckGo, comme sur Android).
    func open(_ typed: String) {
        let t = typed.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        let url: String
        if t.hasPrefix("http://") || t.hasPrefix("https://") { url = t }
        else if !t.contains(" ") && t.contains(".") { url = "https://" + t }
        else { url = "https://duckduckgo.com/?q=" + (t.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? t) }
        guard let u = URL(string: url) else { return }
        started = true
        webView.load(URLRequest(url: u))
    }

    /// Lance la lecture dans la page (son coupé), pour que son lecteur charge la vidéo et qu'on la repère.
    func nudge() {
        guard let u = Bundle.main.url(forResource: "nudge", withExtension: "js"), let js = try? String(contentsOf: u, encoding: .utf8) else { return }
        webView.evaluateJavaScript(js)
    }

    /// En-têtes que le site exige pour la vidéo : page d'origine, navigateur, cookies du site de la vidéo.
    func headers(for video: String) async -> [String: String] {
        var h = ["Referer": webView.url?.absoluteString ?? ""]
        if let ua = try? await webView.evaluateJavaScript("navigator.userAgent") as? String { h["User-Agent"] = ua }
        let host = URL(string: video)?.host ?? ""
        let cookies = await webView.configuration.websiteDataStore.httpCookieStore.allCookies()
        let match = cookies.filter { c in
            let d = c.domain.hasPrefix(".") ? String(c.domain.dropFirst()) : c.domain
            return host == d || host.hasSuffix("." + d)
        }
        if !match.isEmpty { h["Cookie"] = match.map { "\($0.name)=\($0.value)" }.joined(separator: "; ") }
        return h
    }

    /// La vidéo la plus probable d'abord : liste HLS, puis la plus longue.
    var sortedVideos: [FoundVideo] {
        videos.sorted { a, b in
            if a.hls != b.hls { return a.hls }
            return a.duration > b.duration
        }
    }

    // MARK: Messages du script

    nonisolated func userContentController(_ ucc: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any], let t = body["t"] as? String else { return }
        let a = body["a"] as? [Any] ?? []
        Task { @MainActor in self.handle(t, a) }
    }

    private func handle(_ t: String, _ a: [Any]) {
        switch t {
        case "found", "hls":
            guard let u = a.first as? String, u.hasPrefix("http"), !u.hasPrefix("blob:") else { return }
            let d = (a.count > 1 ? a[1] as? Double : nil) ?? 0
            let isHls = t == "hls" || Media.isHls(u)
            if let i = videos.firstIndex(where: { $0.url == u }) {
                if d > videos[i].duration { videos[i].duration = d }
            } else {
                videos.append(FoundVideo(url: u, duration: d, hls: isHls))
            }
        case "image": pageImage = a.first as? String
        case "track":
            guard let u = a.first as? String, !tracks.contains(where: { $0.url == u }) else { return }
            tracks.append((u, a.count > 1 ? a[1] as? String ?? "" : "", a.count > 2 ? a[2] as? String ?? "" : ""))
        case "drm": drm = true
        default: break
        }
    }

    // MARK: Navigation

    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        loading = true
        videos = []
        drm = false
        pageImage = nil
        tracks = []
        syncState()
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        loading = false
        syncState()
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { loading = false; syncState() }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { loading = false; syncState() }

    private func syncState() {
        address = webView.url?.absoluteString ?? address
        title = webView.title ?? ""
        canGoBack = webView.canGoBack
        canGoForward = webView.canGoForward
    }

    /// Fenêtres surgissantes : refusées (presque toujours des pubs) ; un lien « nouvelle fenêtre » touché par
    /// l'utilisateur s'ouvre dans la page actuelle.
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if navigationAction.navigationType == .linkActivated, let u = navigationAction.request.url {
            webView.load(URLRequest(url: u))
        } else {
            popupBlocked = true
        }
        return nil
    }
}

/// Évite le cycle de rétention entre WebKit et le modèle.
final class WeakHandler: NSObject, WKScriptMessageHandler {
    weak var target: WKScriptMessageHandler?
    init(_ t: WKScriptMessageHandler) { target = t }
    func userContentController(_ ucc: WKUserContentController, didReceive message: WKScriptMessage) {
        target?.userContentController(ucc, didReceive: message)
    }
}

/// Bloqueur de pubs : règles WebKit compilées une fois (au premier lancement), puis relues.
enum AdBlocker {
    static let id = "adblock-1"

    @MainActor static func apply(to ucc: WKUserContentController) {
        let store = WKContentRuleListStore.default()
        store?.lookUpContentRuleList(forIdentifier: id) { list, _ in
            if let list { ucc.add(list); return }
            guard let u = Bundle.main.url(forResource: "adblock", withExtension: "json"),
                  let json = try? String(contentsOf: u, encoding: .utf8) else { return }
            store?.compileContentRuleList(forIdentifier: id, encodedContentRuleList: json) { list, _ in
                if let list { ucc.add(list) }
            }
        }
    }
}

struct WebViewHost: UIViewRepresentable {
    let webView: WKWebView
    func makeUIView(context: Context) -> WKWebView { webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

/// L'onglet Navigateur.
struct BrowserView: View {
    @EnvironmentObject var cast: CastController
    @StateObject private var model = BrowserModel()
    @State private var typed = ""
    @State private var showVideos = false
    @State private var showTvs = false
    @FocusState private var editing: Bool

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                TextField(tr("browser_hint"), text: $typed)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .keyboardType(.webSearch)
                    .submitLabel(.go)
                    .focused($editing)
                    .onSubmit { model.open(typed) }
                    .padding(.horizontal, 12).padding(.vertical, 9)
                    .background(Palette.surfaceHigh, in: Capsule())
                if model.loading { ProgressView() }
            }
            .padding(.horizontal, 12).padding(.vertical, 8)

            ZStack(alignment: .bottomTrailing) {
                if model.started {
                    WebViewHost(webView: model.webView)
                } else {
                    VStack(spacing: 10) {
                        Image(systemName: "globe").font(.largeTitle).foregroundStyle(Palette.teal)
                        Text(tr("browser_start_title")).font(.headline)
                        Text(tr("browser_start_body")).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                    }
                    .padding(32)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                if !model.videos.isEmpty {
                    Button { showVideos = true } label: {
                        Label("\(model.videos.count)", systemImage: "tv")
                            .font(.headline).padding(.horizontal, 18).padding(.vertical, 12)
                            .background(Palette.amber, in: Capsule()).foregroundStyle(.black)
                    }
                    .padding(16)
                    .accessibilityLabel(tr("browser_sheet_title"))
                }
            }

            HStack {
                Button { model.webView.goBack() } label: { Image(systemName: "chevron.left") }.disabled(!model.canGoBack)
                    .accessibilityLabel(tr("cd_back"))
                Spacer()
                Button { model.webView.goForward() } label: { Image(systemName: "chevron.right") }.disabled(!model.canGoForward)
                    .accessibilityLabel(tr("cd_forward"))
                Spacer()
                Button { model.nudge() } label: { Image(systemName: "play.rectangle") }.disabled(!model.started)
                    .accessibilityLabel(tr("browser_lp_find"))
                Spacer()
                Button { model.webView.reload() } label: { Image(systemName: "arrow.clockwise") }.disabled(!model.started)
                    .accessibilityLabel(tr("cd_reload"))
            }
            .font(.title3)
            .padding(.horizontal, 24).padding(.vertical, 10)
            .background(Palette.surface)
        }
        .background(Palette.background.ignoresSafeArea())
        .onChange(of: model.address) { _, a in if !editing { typed = a } }
        .onAppear { if let u = Demo.url, !model.started { model.open(u) } }
        .sheet(isPresented: $showVideos) { videoSheet }
        .sheet(isPresented: $showTvs) { TvPicker() }
    }

    private var videoSheet: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(Array(model.sortedVideos.enumerated()), id: \.element.id) { i, v in
                        Button {
                            showVideos = false
                            send(v)
                        } label: {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(model.title.isEmpty ? Media.titleFromUrl(v.url) : model.title).lineLimit(1)
                                    .foregroundStyle(Palette.onSurface)
                                Text([i == 0 ? tr("browser_best") : nil, v.hls ? "HLS" : Media.ext(forMime: Media.guessMime(v.url)).uppercased(),
                                      v.duration > 0 ? Dlna.hms(v.duration) : nil, URL(string: v.url)?.host].compactMap { $0 }.joined(separator: " · "))
                                    .font(.footnote).foregroundStyle(Palette.muted).lineLimit(1)
                            }
                        }
                    }
                } footer: { Text(tr("browser_sheet_hint")) }
                if model.drm {
                    Section { Text(tr("err_drm")).foregroundStyle(Palette.error) }
                }
            }
            .navigationTitle(tr("browser_sheet_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(tr("action_close")) { showVideos = false } } }
        }
        .presentationDetents([.medium, .large])
    }

    private func send(_ v: FoundVideo) {
        if cast.selected == nil { showTvs = true; return }
        let title = model.title.isEmpty ? Media.titleFromUrl(v.url) : model.title
        Task {
            let h = await model.headers(for: v.url)
            // Sous-titres : ceux dans la langue du téléphone d'abord, sinon le premier.
            let lang = Locale.current.language.languageCode?.identifier ?? ""
            let sub = model.tracks.first { $0.lang.hasPrefix(lang) } ?? model.tracks.first
            cast.cast(url: v.url, title: title, headers: h, image: model.pageImage, subtitles: sub?.url)
        }
    }
}
