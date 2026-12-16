import AVFoundation
import UIKit
import VideoToolbox
import PlainShared

/// All capture configuration, control commands and ordered packet writes use the same queue.
final class HardwareCamera: NSObject, IosCameraHost, AVCaptureVideoDataOutputSampleBufferDelegate {
    private let queue = DispatchQueue(label: "plain.camera", qos: .userInitiated)
    private var reader: DispatchSourceRead?
    private var packets: IosCameraPackets?
    private var sessionId = ""
    private var cameras = [UInt8: AVCaptureDevice]()
    private var facing: UInt8 = 0
    private var rotation: Int32 = 90
    private var capture: AVCaptureSession?
    private var currentOutput: AVCaptureVideoDataOutput?
    private var encoder: VTCompressionSession?
    private var forceKey = true
    private var generation = 0
    private var orientationOwner: String?

    override init() {
        super.init()
        NotificationCenter.default.addObserver(self, selector: #selector(background),
            name: UIApplication.didEnterBackgroundNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(rotated),
            name: UIDevice.orientationDidChangeNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(interrupted(_:)),
            name: AVCaptureSession.wasInterruptedNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(interrupted(_:)),
            name: AVCaptureSession.runtimeErrorNotification, object: nil)
    }

    func available() -> Bool { AVCaptureDevice.default(for: .video) != nil }

    func start(session: String, fd: Int32, packets: IosCameraPackets) -> Bool {
        guard UIApplication.shared.applicationState == .active,
              AVCaptureDevice.authorizationStatus(for: .video) == .authorized else { return false }
        let socket = dup(fd)
        guard socket >= 0 else { return false }
        var one: Int32 = 1
        var timeout = timeval(tv_sec: 1, tv_usec: 0)
        guard setsockopt(socket, SOL_SOCKET, SO_NOSIGPIPE, &one, socklen_t(MemoryLayout.size(ofValue: one))) == 0,
              setsockopt(socket, SOL_SOCKET, SO_SNDTIMEO, &timeout, socklen_t(MemoryLayout.size(ofValue: timeout))) == 0 else {
            Darwin.close(socket)
            return false
        }
        if orientationOwner == nil {
            UIDevice.current.beginGeneratingDeviceOrientationNotifications()
        }
        orientationOwner = session
        rotated()
        queue.async {
            self.stop()
            self.sessionId = session
            self.packets = packets
            let source = DispatchSource.makeReadSource(fileDescriptor: socket, queue: self.queue)
            self.reader = source
            source.setCancelHandler { Darwin.close(socket) }
            source.setEventHandler { [weak self] in
                guard let self, self.reader?.handle == UInt(socket) else { return }
                var next: UInt8 = 0
                guard recv(socket, &next, 1, MSG_DONTWAIT) == 1, let device = self.cameras[next] else {
                    self.stop()
                    return
                }
                self.stopLens()
                self.facing = next
                if !self.open(device) { self.stop() }
            }
            source.resume()
            self.cameras[1] = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front)
            for type: AVCaptureDevice.DeviceType in [.builtInTripleCamera, .builtInDualWideCamera, .builtInDualCamera, .builtInWideAngleCamera] {
                if let camera = AVCaptureDevice.default(type, for: .video, position: .back) {
                    self.cameras[2] = camera
                    break
                }
            }
            let mask = self.cameras.keys.reduce(UInt8(0), |)
            if mask == 0 || !self.sendBytes(Data([mask])) { self.stop() }
        }
        return true
    }

    @objc private func background() { queue.async { self.stop() } }

    @objc private func interrupted(_ notification: Foundation.Notification) {
        guard let session = notification.object as? AVCaptureSession else { return }
        queue.async { if session === self.capture { self.stop() } }
    }

    @objc private func rotated() {
        let orientation = UIDevice.current.orientation
        queue.async {
            switch orientation {
            case .portrait: self.rotation = 90
            case .portraitUpsideDown: self.rotation = 270
            case .landscapeLeft: self.rotation = 0
            case .landscapeRight: self.rotation = 180
            default: break
            }
        }
    }

    private func stopLens() {
        generation += 1
        currentOutput?.setSampleBufferDelegate(nil, queue: nil)
        currentOutput = nil
        capture?.stopRunning()
        capture = nil
        if let encoder { VTCompressionSessionInvalidate(encoder) }
        encoder = nil
        forceKey = true
        if let device = cameras[facing], device.isTorchActive, (try? device.lockForConfiguration()) != nil {
            device.torchMode = .off
            device.unlockForConfiguration()
        }
        facing = 0
    }

    private func stop() {
        stopLens()
        reader?.cancel()
        reader = nil
        packets = nil
        cameras.removeAll()
        let previous = sessionId
        sessionId = ""
        DispatchQueue.main.async {
            if self.orientationOwner == previous {
                UIDevice.current.endGeneratingDeviceOrientationNotifications()
                self.orientationOwner = nil
            }
        }
    }

    private func open(_ device: AVCaptureDevice) -> Bool {
        let session = AVCaptureSession()
        let output = AVCaptureVideoDataOutput()
        guard let input = try? AVCaptureDeviceInput(device: device), session.canAddInput(input) else { return false }
        session.addInput(input)
        guard session.canSetSessionPreset(.hd1280x720), session.canAddOutput(output) else { return false }
        session.sessionPreset = .hd1280x720
        output.alwaysDiscardsLateVideoFrames = true
        output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange]
        session.addOutput(output)
        output.setSampleBufferDelegate(self, queue: queue)
        currentOutput = output
        guard VTCompressionSessionCreate(allocator: nil, width: 1280, height: 720, codecType: kCMVideoCodecType_H264,
            encoderSpecification: nil, imageBufferAttributes: nil, compressedDataAllocator: nil,
            outputCallback: nil, refcon: nil, compressionSessionOut: &encoder) == noErr, let encoder else { return false }
        let properties: [CFString: Any] = [
            kVTCompressionPropertyKey_RealTime: true,
            kVTCompressionPropertyKey_AllowFrameReordering: false,
            kVTCompressionPropertyKey_AverageBitRate: 4_000_000,
            kVTCompressionPropertyKey_MaxKeyFrameInterval: 60,
            kVTCompressionPropertyKey_MaxKeyFrameIntervalDuration: 2,
            kVTCompressionPropertyKey_ExpectedFrameRate: 30
        ]
        guard VTSessionSetProperties(encoder, propertyDictionary: properties as CFDictionary) == noErr,
              VTCompressionSessionPrepareToEncodeFrames(encoder) == noErr else { return false }
        capture = session
        session.startRunning()
        guard session.isRunning, (try? device.lockForConfiguration()) != nil else { return false }
        defer { device.unlockForConfiguration() }
        let initial = 1 / multiplier(device)
        device.videoZoomFactor = min(device.maxAvailableVideoZoomFactor, max(device.minAvailableVideoZoomFactor, initial))
        if device.hasTorch { device.torchMode = .off }
        return true
    }

    // A virtual multi-camera device may use the ultra-wide lens as its native 1x.
    private func multiplier(_ device: AVCaptureDevice) -> CGFloat {
        if #available(iOS 18.0, *) { return device.displayVideoZoomFactorMultiplier }
        if device.constituentDevices.contains(where: { $0.deviceType == .builtInUltraWideCamera }),
           let wide = device.virtualDeviceSwitchOverVideoZoomFactors.first { return 1 / CGFloat(truncating: wide) }
        return 1
    }

    private func lens(_ session: String, _ front: Bool) -> AVCaptureDevice? {
        guard session == sessionId, facing == (front ? 1 : 2), capture?.isRunning == true else { return nil }
        return cameras[facing]
    }

    private func state(_ d: AVCaptureDevice) -> CameraLensState {
        let scale = multiplier(d) * 100
        return CameraLensState(minZoomPercent: Int32(ceil(d.minAvailableVideoZoomFactor * scale)),
            maxZoomPercent: Int32(floor(d.maxAvailableVideoZoomFactor * scale)),
            zoomPercent: Int32((d.videoZoomFactor * scale).rounded()),
            torchAvailable: d.isTorchAvailable, torch: d.torchMode == .on)
    }

    func controls(session: String, front: Bool) -> CameraLensState? {
        queue.sync { lens(session, front).map(state) }
    }

    func setZoom(session: String, front: Bool, percent: Int32) -> CameraLensState? {
        queue.sync {
            guard let device = lens(session, front), (try? device.lockForConfiguration()) != nil else { return nil }
            defer { device.unlockForConfiguration() }
            let value = CGFloat(percent) / (100 * multiplier(device))
            guard value >= device.minAvailableVideoZoomFactor, value <= device.maxAvailableVideoZoomFactor else { return nil }
            device.videoZoomFactor = value
            return state(device)
        }
    }

    func setTorch(session: String, front: Bool, enabled: Bool) -> CameraLensState? {
        queue.sync {
            guard let device = lens(session, front), device.hasTorch, (!enabled || device.isTorchAvailable),
                  (try? device.lockForConfiguration()) != nil else { return nil }
            defer { device.unlockForConfiguration() }
            let mode: AVCaptureDevice.TorchMode = enabled ? .on : .off
            guard device.isTorchModeSupported(mode) else { return nil }
            device.torchMode = mode
            return state(device)
        }
    }

    func requestKeyFrame(session: String, front: Bool) -> Bool {
        queue.sync {
            guard lens(session, front) != nil else { return false }
            forceKey = true
            return true
        }
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sample: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard output === currentOutput, let encoder, let image = CMSampleBufferGetImageBuffer(sample) else { return }
        let timestamp = CMSampleBufferGetPresentationTimeStamp(sample)
        let pts = CMTimeConvertScale(timestamp, timescale: 1_000_000, method: .default).value
        let epoch = generation
        let angle = facing == 1 && rotation % 180 == 0 ? 180 - rotation : rotation
        let options = forceKey ? [kVTEncodeFrameOptionKey_ForceKeyFrame: true] as CFDictionary : nil
        forceKey = false
        let status = VTCompressionSessionEncodeFrame(encoder, imageBuffer: image,
            presentationTimeStamp: timestamp, duration: CMSampleBufferGetDuration(sample),
            frameProperties: options, infoFlagsOut: nil) { [weak self] status, flags, encoded in
            guard !flags.contains(.frameDropped) else { return }
            self?.queue.async { [weak self] in
                guard let self, self.generation == epoch, let packets = self.packets else { return }
                guard status == noErr, let encoded, let (payload, key) = Self.annexB(encoded) else {
                    self.stop()
                    return
                }
                let frame = packets.packet(pts: pts, key: key, rotation: angle, payload: payload)
                var size = UInt32(frame.count).bigEndian
                var packet = Data([self.facing])
                withUnsafeBytes(of: &size) { packet.append(contentsOf: $0) }
                packet.append(frame)
                if !self.sendBytes(packet) { self.stop() }
            }
        }
        if status != noErr { stop() }
    }

    private func sendBytes(_ data: Data) -> Bool {
        guard let fd = reader?.handle else { return false }
        return data.withUnsafeBytes { raw in
            guard let start = raw.baseAddress else { return false }
            var sent = 0
            while sent < raw.count {
                let n = Darwin.send(Int32(fd), start.advanced(by: sent), raw.count - sent, 0)
                if n < 0 && errno == EINTR { continue }
                if n <= 0 { return false }
                sent += n
            }
            return true
        }
    }

    // VideoToolbox returns length-prefixed NAL units with format parameters out of band.
    private static func annexB(_ sample: CMSampleBuffer) -> (Data, Bool)? {
        guard let format = CMSampleBufferGetFormatDescription(sample),
              let buffer = CMSampleBufferGetDataBuffer(sample) else { return nil }
        let attachments = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: false) as? [[CFString: Any]]
        let key = attachments?.first?[kCMSampleAttachmentKey_NotSync] as? Bool != true
        var count = 0
        var lengthSize: Int32 = 0
        guard CMVideoFormatDescriptionGetH264ParameterSetAtIndex(format, parameterSetIndex: 0,
            parameterSetPointerOut: nil, parameterSetSizeOut: nil, parameterSetCountOut: &count,
            nalUnitHeaderLengthOut: &lengthSize) == noErr, lengthSize == 4 else { return nil }
        var result = Data()
        let prefix: [UInt8] = [0, 0, 0, 1]
        if key {
            for index in 0..<count {
                var bytes: UnsafePointer<UInt8>?
                var size = 0
                guard CMVideoFormatDescriptionGetH264ParameterSetAtIndex(format, parameterSetIndex: index,
                    parameterSetPointerOut: &bytes, parameterSetSizeOut: &size,
                    parameterSetCountOut: nil, nalUnitHeaderLengthOut: nil) == noErr, let bytes else { return nil }
                result.append(contentsOf: prefix)
                result.append(bytes, count: size)
            }
        }
        let total = CMBlockBufferGetDataLength(buffer)
        guard total > 4, total + result.count <= 1_048_576 - 14 else { return nil }
        var offset = result.count
        result.count += total
        let copied = result.withUnsafeMutableBytes { bytes in
            CMBlockBufferCopyDataBytes(buffer, atOffset: 0, dataLength: total,
                destination: bytes.baseAddress!.advanced(by: offset))
        }
        guard copied == noErr else { return nil }
        while offset < result.count {
            guard offset + 4 <= result.count else { return nil }
            let size = result[offset..<(offset + 4)].reduce(0) { ($0 << 8) | Int($1) }
            guard size > 0, size <= result.count - offset - 4 else { return nil }
            result.replaceSubrange(offset..<(offset + 4), with: prefix)
            offset += 4 + size
        }
        return (result, key)
    }
}
