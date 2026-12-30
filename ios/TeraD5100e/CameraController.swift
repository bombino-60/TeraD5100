import Foundation
import AVFoundation
import SwiftUI

final class CameraController: NSObject, ObservableObject, AVCaptureMetadataOutputObjectsDelegate {
    let session = AVCaptureSession()
    private let queue = DispatchQueue(label: "terad5100.camera")
    private var configured = false
    private var videoInput: AVCaptureDeviceInput?

    @Published var authorized = false
    @Published var torchAvailable = false
    @Published var torchOn = false
    @Published var errorText = ""

    var onCodeScanned: ((String, String) -> Void)?

    func prepare() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            DispatchQueue.main.async {
                self.authorized = true
                self.errorText = ""
            }
            start()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { granted in
                DispatchQueue.main.async {
                    self.authorized = granted
                    if granted { self.start() } else { self.errorText = "Permesso fotocamera necessario." }
                }
            }
        default:
            DispatchQueue.main.async {
                self.authorized = false
                self.errorText = "Permesso fotocamera necessario."
            }
        }
    }

    func start() {
        queue.async { [weak self] in
            guard let self = self else { return }
            if !self.configured { self.configureIfNeeded() }
            guard self.configured else { return }
            if !self.session.isRunning { self.session.startRunning() }
        }
    }

    func stop() {
        queue.async { [weak self] in
            guard let self = self else { return }
            if self.session.isRunning { self.session.stopRunning() }
        }
    }

    private func configureIfNeeded() {
        guard !configured else { return }
        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back) else {
            DispatchQueue.main.async { self.errorText = "Fotocamera non disponibile." }
            return
        }
        do {
            let input = try AVCaptureDeviceInput(device: device)
            session.beginConfiguration()
            if session.canSetSessionPreset(.high) { session.sessionPreset = .high }
            if session.canAddInput(input) {
                session.addInput(input)
                videoInput = input
            }
            let output = AVCaptureMetadataOutput()
            if session.canAddOutput(output) {
                session.addOutput(output)
                let wanted: [AVMetadataObject.ObjectType] = [
                    .qr, .ean13, .ean8, .code128, .code39, .code93, .upce,
                    .pdf417, .aztec, .dataMatrix, .itf14, .interleaved2of5
                ]
                let available = output.availableMetadataObjectTypes
                output.metadataObjectTypes = wanted.filter { available.contains($0) }
                output.setMetadataObjectsDelegate(self, queue: DispatchQueue.main)
            }
            session.commitConfiguration()
            configured = true
            DispatchQueue.main.async {
                self.torchAvailable = device.hasTorch
                self.torchOn = false
                self.errorText = ""
            }
        } catch {
            DispatchQueue.main.async { self.errorText = "Fotocamera non disponibile." }
        }
    }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput metadataObjects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard let code = metadataObjects.compactMap({ $0 as? AVMetadataMachineReadableCodeObject }).first,
              let value = code.stringValue, !value.isEmpty else { return }
        onCodeScanned?(value, code.type.rawValue)
    }

    func toggleTorch() {
        queue.async { [weak self] in
            guard let self = self, let device = self.videoInput?.device, device.hasTorch else { return }
            do {
                try device.lockForConfiguration()
                let next = device.torchMode != .on
                if device.isTorchModeSupported(next ? .on : .off) {
                    device.torchMode = next ? .on : .off
                }
                device.unlockForConfiguration()
                DispatchQueue.main.async {
                    self.torchAvailable = true
                    self.torchOn = next
                }
            } catch {
                DispatchQueue.main.async { self.torchOn = false }
            }
        }
    }
}

final class PhotoCaptureController: NSObject, ObservableObject, AVCapturePhotoCaptureDelegate {
    let session = AVCaptureSession()
    private let queue = DispatchQueue(label: "terad5100.photo.camera")
    private let photoOutput = AVCapturePhotoOutput()
    private var configured = false
    private var videoInput: AVCaptureDeviceInput?
    private var captureCompletion: ((Data?) -> Void)?
    private var capturing = false

    @Published var ready = false
    @Published var torchAvailable = false
    @Published var torchOn = false
    @Published var errorText = ""

    func start() {
        queue.async { [weak self] in
            guard let self = self else { return }
            if !self.configured { self.configureIfNeeded() }
            guard self.configured else { return }
            if !self.session.isRunning { self.session.startRunning() }
            DispatchQueue.main.async { self.ready = true }
        }
    }

    func stop() {
        queue.async { [weak self] in
            guard let self = self else { return }
            if let device = self.videoInput?.device, device.hasTorch {
                try? device.lockForConfiguration()
                device.torchMode = .off
                device.unlockForConfiguration()
            }
            if self.session.isRunning { self.session.stopRunning() }
        }
    }

    private func configureIfNeeded() {
        guard !configured else { return }
        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back) else {
            DispatchQueue.main.async { self.errorText = "Fotocamera non disponibile." }
            return
        }
        do {
            let input = try AVCaptureDeviceInput(device: device)
            session.beginConfiguration()
            if session.canSetSessionPreset(.photo) { session.sessionPreset = .photo }
            if session.canAddInput(input) {
                session.addInput(input)
                videoInput = input
            }
            if session.canAddOutput(photoOutput) {
                session.addOutput(photoOutput)
            }
            session.commitConfiguration()
            configured = true
            DispatchQueue.main.async {
                self.torchAvailable = device.hasTorch
                self.torchOn = false
            }
        } catch {
            DispatchQueue.main.async { self.errorText = "Fotocamera non disponibile." }
        }
    }

    func capture(completion: @escaping (Data?) -> Void) {
        queue.async { [weak self] in
            guard let self = self, self.configured, self.session.isRunning, !self.capturing else {
                DispatchQueue.main.async { completion(nil) }
                return
            }
            self.capturing = true
            self.captureCompletion = completion
            let settings = AVCapturePhotoSettings()
            self.photoOutput.capturePhoto(with: settings, delegate: self)
        }
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?) {
        let data = error == nil ? photo.fileDataRepresentation() : nil
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            self.capturing = false
            let cb = self.captureCompletion
            self.captureCompletion = nil
            cb?(data)
        }
    }

    func toggleTorch() {
        queue.async { [weak self] in
            guard let self = self, let device = self.videoInput?.device, device.hasTorch else { return }
            do {
                try device.lockForConfiguration()
                let next = device.torchMode != .on
                if device.isTorchModeSupported(next ? .on : .off) {
                    device.torchMode = next ? .on : .off
                }
                device.unlockForConfiguration()
                DispatchQueue.main.async {
                    self.torchAvailable = true
                    self.torchOn = next
                }
            } catch {
                DispatchQueue.main.async { self.torchOn = false }
            }
        }
    }
}

struct CameraPreviewView: UIViewRepresentable {
    let session: AVCaptureSession

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var videoPreviewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    func makeUIView(context: Context) -> PreviewView {
        let view = PreviewView()
        view.backgroundColor = .black
        view.videoPreviewLayer.session = session
        view.videoPreviewLayer.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ uiView: PreviewView, context: Context) {
        if uiView.videoPreviewLayer.session !== session {
            uiView.videoPreviewLayer.session = session
        }
    }
}
