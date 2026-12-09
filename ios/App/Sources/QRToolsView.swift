import AVFoundation
import CoreImage.CIFilterBuiltins
import SwiftUI
import UIKit

/// Crisp high-contrast black-on-white QR code renderer (never inverted in dark mode per `design.md`).
public struct QRCodeImageView: View {
    let content: String

    public init(content: String) {
        self.content = content
    }

    public var body: some View {
        Group {
            if let image = generateQR(from: content) {
                Image(uiImage: image)
                    .interpolation(.none)
                    .resizable()
                    .scaledToFit()
                    .padding(12)
                    .background(Color.white, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(Color.white)
                    .overlay {
                        Text("QR tidak tersedia")
                            .font(TaneType.caption)
                            .foregroundStyle(Color.black)
                    }
            }
        }
        .accessibilityLabel("Kode QR")
    }

    private func generateQR(from string: String) -> UIImage? {
        let context = CIContext()
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(string.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by: CGAffineTransform(scaleX: 8, y: 8))
        guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

/// Native iOS camera QR scanner with graceful simulator / permission-denied manual fallback.
public struct QRScannerSheet: View {
    @Environment(\.tanePalette) private var palette
    @Environment(\.dismiss) private var dismiss

    let onScanned: (String) -> Void
    @State private var manualText = ""
    @State private var cameraStatus: AVAuthorizationStatus = AVCaptureDevice.authorizationStatus(for: .video)

    public init(onScanned: @escaping (String) -> Void) {
        self.onScanned = onScanned
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                if cameraStatus == .authorized && AVCaptureDevice.default(for: .video) != nil {
                    ZStack {
                        QRCameraPreview { code in
                            TaneHaptics.success()
                            onScanned(code)
                            dismiss()
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))

                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .strokeBorder(palette.tint, lineWidth: 2.5)
                            .frame(width: 210, height: 210)
                    }
                    .frame(height: 300)
                    .padding(.horizontal, 18)
                } else {
                    TaneCard {
                        Text("Kamera tidak aktif atau tidak tersedia di perangkat ini.")
                            .font(TaneType.subhead)
                            .foregroundStyle(palette.secondary)
                        if cameraStatus == .notDetermined {
                            TaneSoftButton("Izinkan kamera", systemImage: "camera.fill") {
                                Task {
                                    let granted = await AVCaptureDevice.requestAccess(for: .video)
                                    cameraStatus = granted ? .authorized : .denied
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 18)
                }

                VStack(alignment: .leading, spacing: 8) {
                    Text("Atau masukkan nomor seri / tautan QR")
                        .font(TaneType.footnote)
                        .foregroundStyle(palette.secondary)
                    TextField("SA-POT-...", text: $manualText)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .padding(12)
                        .background(palette.raised, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    TanePrimaryButton("Gunakan kode ini", disabled: manualText.trimmingCharacters(in: .whitespaces).isEmpty) {
                        onScanned(manualText)
                        dismiss()
                    }
                }
                .padding(.horizontal, 18)

                Spacer()
            }
            .padding(.top, 16)
            .background(palette.canvas.ignoresSafeArea())
            .navigationTitle("Pindai QR produk")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Tutup") { dismiss() } }
            }
        }
    }
}

private struct QRCameraPreview: UIViewControllerRepresentable {
    let onScanned: (String) -> Void

    func makeUIViewController(context: Context) -> QRCameraViewController {
        let vc = QRCameraViewController()
        vc.onScanned = onScanned
        return vc
    }

    func updateUIViewController(_ uiViewController: QRCameraViewController, context: Context) {}
}

private final class SendableSessionBox: @unchecked Sendable {
    let session: AVCaptureSession
    init(session: AVCaptureSession) { self.session = session }
}

@MainActor
private final class QRCameraViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onScanned: ((String) -> Void)?
    nonisolated(unsafe) private let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "id.smartagro.tane.qr.session")
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var didEmit = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input)
        else { return }
        session.addInput(input)

        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else { return }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        output.metadataObjectTypes = [.qr]

        let layer = AVCaptureVideoPreviewLayer(session: session)
        layer.videoGravity = .resizeAspectFill
        layer.frame = view.bounds
        view.layer.addSublayer(layer)
        previewLayer = layer

        let box = SendableSessionBox(session: session)
        sessionQueue.async {
            box.session.startRunning()
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        let box = SendableSessionBox(session: session)
        sessionQueue.async {
            if box.session.isRunning { box.session.stopRunning() }
        }
    }

    nonisolated func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard let readable = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let code = readable.stringValue, !code.isEmpty
        else { return }
        Task { @MainActor in
            guard !self.didEmit else { return }
            self.didEmit = true
            self.onScanned?(code)
        }
    }
}
