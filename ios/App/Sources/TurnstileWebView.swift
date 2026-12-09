import SwiftUI
import WebKit

/// Opt-in Cloudflare Turnstile human-verification widget rendered inside `WKWebView`
/// matching Android `TurnstileChallenge.kt`. Never bypasses challenges; displays the genuine widget to the user.
public struct TurnstileChallengeSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss

    let siteKey: String
    let actionName: String
    let onToken: (String) -> Void

    @State private var errorText: String?

    public init(siteKey: String, actionName: String, onToken: @escaping (String) -> Void) {
        self.siteKey = siteKey
        self.actionName = actionName
        self.onToken = onToken
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                Text("Selesaikan verifikasi singkat sebelum melanjutkan.")
                    .font(TaneType.subhead)
                    .foregroundStyle(palette.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 20)

                if let errorText {
                    Text(errorText)
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.warn)
                }

                TurnstileWebRepresentable(
                    siteKey: siteKey,
                    actionName: actionName,
                    isDark: palette.isDark,
                    onToken: { token in
                        TaneHaptics.success()
                        onToken(token)
                        dismiss()
                    },
                    onError: { msg in
                        errorText = msg
                    }
                )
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
    let onError: (String) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onToken: onToken, onError: onError)
    }

    func makeUIView(context: Context) -> WKWebView {
        let controller = WKUserContentController()
        controller.add(context.coordinator, name: "taneTurnstile")
        let config = WKWebViewConfiguration()
        config.userContentController = controller
        config.websiteDataStore = .nonPersistent()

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
                    callback: function(token) {
                      window.webkit.messageHandlers.taneTurnstile.postMessage({ ok: true, token: token });
                    },
                    'error-callback': function() {
                      window.webkit.messageHandlers.taneTurnstile.postMessage({ ok: false, message: 'Verifikasi gagal dimuat. Coba ulang.' });
                    }
                  });
                } else if (++tries > 40) {
                  clearInterval(timer);
                  window.webkit.messageHandlers.taneTurnstile.postMessage({ ok: false, message: 'Widget verifikasi tidak merespons.' });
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

    @MainActor
    final class Coordinator: NSObject, WKScriptMessageHandler {
        let onToken: (String) -> Void
        let onError: (String) -> Void

        init(onToken: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
            self.onToken = onToken
            self.onError = onError
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? [String: Any] else { return }
            if (body["ok"] as? Bool) == true, let token = body["token"] as? String, !token.isEmpty {
                onToken(token)
            } else {
                onError((body["message"] as? String) ?? "Verifikasi gagal.")
            }
        }
    }
}
