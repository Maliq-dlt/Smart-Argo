import SwiftUI
import TaneCore
import WebKit

/// Opt-in Cloudflare Turnstile human-verification widget rendered inside `WKWebView`
/// matching Android `TurnstileChallenge.kt`. Never bypasses challenges; displays the genuine widget to the user.
public struct TurnstileChallengeSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss

    let siteKey: String
    let actionName: String
    let onToken: (String) -> Void

    @State private var progress = VerificationProgress()

    public init(siteKey: String, actionName: String, onToken: @escaping (String) -> Void) {
        self.siteKey = siteKey
        self.actionName = actionName
        self.onToken = onToken
    }

    public var body: some View {
        let attempt = progress.attempt
        NavigationStack {
            VStack(spacing: 14) {
                if progress.phase == .retry {
                    Text("Pemeriksaan belum selesai. Periksa koneksi.")
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.warn)
                        .multilineTextAlignment(.center)
                    TaneSoftButton("Coba lagi", systemImage: "arrow.clockwise") { progress.retry() }
                } else {
                    Text(progress.phase == .interactive ? "Selesaikan verifikasi singkat." : "Memeriksa keamanan secara otomatis…")
                        .font(TaneType.subhead)
                        .foregroundStyle(palette.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 20)
                }

                TurnstileWebRepresentable(
                    siteKey: siteKey,
                    actionName: actionName,
                    isDark: palette.isDark,
                    onToken: { token in
                        guard progress.finish(from: attempt) else { return }
                        TaneHaptics.success()
                        onToken(token)
                        dismiss()
                    },
                    onInteraction: { progress.showInteraction($0, from: attempt) },
                    onError: { progress.fail(from: attempt) }
                )
                .id(attempt)
                .task(id: progress) {
                    guard progress.phase == .waiting else { return }
                    do { try await Task.sleep(for: .seconds(20)) } catch { return }
                    guard !Task.isCancelled else { return }
                    progress.timeout(from: attempt)
                }
                .frame(height: 120)
                .padding(.horizontal, 16)

                Spacer()
            }
            .padding(.top, 20)
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Verifikasi keamanan")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Batal") { dismiss() } }
            }
        }
    }
}

private struct TurnstileWebRepresentable: UIViewRepresentable {
    let siteKey: String
    let actionName: String
    let isDark: Bool
    let onToken: (String) -> Void
    let onInteraction: (Bool) -> Void
    let onError: () -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onToken: onToken, onInteraction: onInteraction, onError: onError)
    }

    func makeUIView(context: Context) -> WKWebView {
        let controller = WKUserContentController()
        controller.add(context.coordinator, name: "taneTurnstile")
        let config = WKWebViewConfiguration()
        config.userContentController = controller
        // Cloudflare's WebView requirements: cookies and storage must persist for the challenge to finish; a
        // non-persistent store made it restart or fail. Turnstile keeps only its own challenge state there.
        config.websiteDataStore = .default()

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.scrollView.isScrollEnabled = false

        let safeKey = siteKey.filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
        let safeAction = actionName.filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
        let theme = isDark ? "dark" : "light"
        let html = """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width,initial-scale=1.0">
          <script src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit" async defer></script>
          <style>body{margin:0;display:flex;justify-content:center;align-items:center;min-height:96px;background:transparent;}</style>
        </head>
        <body>
          <div id="cf"></div>
          <script>
            window.addEventListener('load', function() {
              var tries = 0;
              var timer = setInterval(function() {
                if (window.turnstile) {
                  clearInterval(timer);
                  window.turnstile.render('#cf', {
                    sitekey: '\(safeKey)',
                    action: '\(safeAction)',
                    theme: '\(theme)',
                    'refresh-expired': 'auto',
                    'before-interactive-callback': function() {
                      window.webkit.messageHandlers.taneTurnstile.postMessage({ interactive: true });
                    },
                    'after-interactive-callback': function() {
                      window.webkit.messageHandlers.taneTurnstile.postMessage({ interactive: false });
                    },
                    callback: function(token) {
                      window.webkit.messageHandlers.taneTurnstile.postMessage({ ok: true, token: token });
                    },
                    'expired-callback': function() {
                      window.webkit.messageHandlers.taneTurnstile.postMessage({ ok: false });
                    },
                    'error-callback': function() {
                      window.webkit.messageHandlers.taneTurnstile.postMessage({ ok: false });
                    }
                  });
                } else if (++tries > 40) {
                  clearInterval(timer);
                  window.webkit.messageHandlers.taneTurnstile.postMessage({ ok: false });
                }
              }, 150);
            });
          </script>
        </body>
        </html>
        """
        webView.loadHTMLString(html, baseURL: URL(string: "https://live.smart-agro-demo.pages.dev"))
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.stopLoading()
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "taneTurnstile")
    }

    @MainActor
    final class Coordinator: NSObject, WKScriptMessageHandler {
        let onToken: (String) -> Void
        let onInteraction: (Bool) -> Void
        let onError: () -> Void

        init(onToken: @escaping (String) -> Void, onInteraction: @escaping (Bool) -> Void, onError: @escaping () -> Void) {
            self.onToken = onToken
            self.onInteraction = onInteraction
            self.onError = onError
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? [String: Any] else { return }
            if let interactive = body["interactive"] as? Bool {
                onInteraction(interactive)
            } else if (body["ok"] as? Bool) == true, let token = body["token"] as? String, !token.isEmpty {
                onToken(token)
            } else {
                onError()
            }
        }
    }
}
