import Network
import Observation
import RepCore
import SwiftUI
import WebKit

/// The one YouTube player for the whole session, above the exercise pages. Swiping calls `show`.
@MainActor @Observable
final class VideoController: NSObject {
    private(set) var muted = true
    private(set) var failed = false
    private(set) var second = 0.0
    private(set) var duration = 0.0
    private(set) var loopStart = 0
    private(set) var loopEnd = 0

    @ObservationIgnored private var videoId: String?
    @ObservationIgnored private var playing = false
    @ObservationIgnored private var ready = false

    @ObservationIgnored private(set) lazy var web: WKWebView = {
        let c = WKWebViewConfiguration()
        c.allowsInlineMediaPlayback = true
        c.mediaTypesRequiringUserActionForPlayback = []
        c.userContentController.add(MessageProxy(self), name: "rep")
        let w = WKWebView(frame: .zero, configuration: c)
        w.isOpaque = false
        w.backgroundColor = .clear
        w.scrollView.isScrollEnabled = false
        w.navigationDelegate = self
        load(w)
        return w
    }()

    /// YouTube identifies an app by its bundle id as an https origin; without it embeds fail (error 153).
    private func load(_ w: WKWebView) {
        ready = false
        let origin = "https://" + (Bundle.main.bundleIdentifier ?? "app.rep.ios").lowercased()
        w.loadHTMLString(Self.page.replacingOccurrences(of: "ORIGIN", with: origin), baseURL: URL(string: origin))
    }

    func show(_ id: String, start: Int, end: Int, playing: Bool) {
        if id != videoId { failed = false; second = Double(start); duration = 0 }
        videoId = id; loopStart = start; loopEnd = end; self.playing = playing
        run("show(id, start, play, muted)", ["id": id, "start": start, "play": playing, "muted": muted])
    }

    /// Remembered, so it also holds for a player that is still loading.
    func setPlaying(_ on: Bool) {
        playing = on
        run(on ? "p.playVideo()" : "p.pauseVideo()")
    }
    func toggleMute() {
        muted.toggle()
        run(muted ? "p.mute()" : "p.unMute()")
    }

    /// The player script couldn't load while offline: try again.
    func retry() { if !ready { load(web) } }

    private func run(_ js: String, _ args: [String: Any] = [:]) {
        guard ready else { return }
        web.callAsyncJavaScript(js, arguments: args, in: nil, in: .page) { _ in }
    }

    fileprivate func receive(_ body: Any) {
        guard let m = body as? [String: Any], let kind = m["k"] as? String else { return }
        let v = (m["v"] as? NSNumber)?.doubleValue ?? 0
        switch kind {
        case "ready":
            ready = true
            if let videoId { show(videoId, start: loopStart, end: loopEnd, playing: playing) }
        case "time":
            second = v
            if loopEnd > loopStart, v >= Double(loopEnd) { run("p.seekTo(t, true)", ["t": loopStart]) }
        case "duration": duration = v
        case "ended": run("p.seekTo(t, true); p.playVideo()", ["t": loopStart])
        case "error": failed = true
        default: break
        }
    }

    private static let page = """
    <!doctype html><html><head>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="referrer" content="strict-origin-when-cross-origin">
    <style>html, body { margin: 0; height: 100%; background: #141416; overflow: hidden } #p, iframe { width: 100%; height: 100%; border: 0 }</style>
    </head><body><div id="p"></div>
    <script>
    let p;
    const send = (k, v) => webkit.messageHandlers.rep.postMessage({ k, v: v || 0 });
    function show(id, start, play, muted) {
      if (muted) p.mute(); else p.unMute();
      const v = { videoId: id, startSeconds: start };
      if (play) p.loadVideoById(v); else p.cueVideoById(v);
    }
    function onYouTubeIframeAPIReady() {
      p = new YT.Player('p', {
        width: '100%', height: '100%',
        playerVars: { controls: 0, rel: 0, iv_load_policy: 3, fs: 0, mute: 1, playsinline: 1, disablekb: 1, origin: 'ORIGIN' },
        events: {
          onReady: () => send('ready'),
          onError: e => send('error', e.data),
          onStateChange: e => {
            if (e.data === YT.PlayerState.PLAYING) send('duration', p.getDuration());
            if (e.data === YT.PlayerState.ENDED) send('ended');
          }
        }
      });
      setInterval(() => { if (p.getPlayerState && p.getPlayerState() === 1) send('time', p.getCurrentTime()) }, 250);
    }
    </script>
    <script src="https://www.youtube.com/iframe_api"></script>
    </body></html>
    """
}

extension VideoController: WKNavigationDelegate {
    /// The player stays in its box: links to YouTube open outside Rep.
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction) async -> WKNavigationActionPolicy {
        guard action.navigationType == .linkActivated else { return .allow }
        if let url = action.request.url { await UIApplication.shared.open(url) }
        return .cancel
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { load(webView) }
}

/// The web view keeps its message handler alive; this stops it keeping the controller alive too.
private final class MessageProxy: NSObject, WKScriptMessageHandler {
    weak var target: VideoController?
    init(_ t: VideoController) { target = t }
    func userContentController(_ c: WKUserContentController, didReceive message: WKScriptMessage) { target?.receive(message.body) }
}

struct YouTubeView: UIViewRepresentable {
    var controller: VideoController
    func makeUIView(context: Context) -> WKWebView { controller.web }
    func updateUIView(_ view: WKWebView, context: Context) {}
}

/// Whether videos can stream right now, following the "videos on mobile data" setting.
@MainActor @Observable
final class NetworkStatus {
    private(set) var online = false
    private(set) var metered = false
    @ObservationIgnored private let monitor = NWPathMonitor()

    init() {
        monitor.pathUpdateHandler = { [weak self] path in
            let online = path.status == .satisfied, metered = path.isExpensive
            Task { @MainActor in self?.online = online; self?.metered = metered }
        }
        monitor.start(queue: .main)
    }
    deinit { monitor.cancel() }

    func canStream(onData: Bool) -> Bool { online && (onData || !metered) }
}
