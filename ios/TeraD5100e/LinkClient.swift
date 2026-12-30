import Foundation
import Darwin

final class LinkClient {
    static let defaultPort = 51700
    static let discoveryPort = 51701
    static let discoveryMessage = "TERAD5100_DISCOVER"
    static let receiverApp = "TeraD5100-Ricevitore"

    private let stateLock = NSLock()
    private var fd: Int32 = -1
    private var _connected = false
    private var _host = ""
    private var _port = LinkClient.defaultPort
    private var _receiverName = ""
    private var pendingAcks: [String: (Bool) -> Void] = [:]
    private var generation = 0
    private var userDisconnected = false
    private let connectQueue = DispatchQueue(label: "terad5100.link.connect")
    private let readQueue = DispatchQueue(label: "terad5100.link.read")
    private let writeLock = NSLock()

    var onConnectionChange: ((Bool, String) -> Void)?

    var isConnected: Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        return _connected
    }

    var host: String {
        stateLock.lock(); defer { stateLock.unlock() }
        return _host
    }

    var port: Int {
        stateLock.lock(); defer { stateLock.unlock() }
        return _port
    }

    var receiverName: String {
        stateLock.lock(); defer { stateLock.unlock() }
        return _receiverName
    }

    func connect(host: String, port: Int) {
        let h = host.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !h.isEmpty, port > 0, port < 65536 else { return }
        stateLock.lock()
        if _connected && _host == h && _port == port {
            stateLock.unlock()
            return
        }
        generation += 1
        let gen = generation
        _host = h
        _port = port
        userDisconnected = false
        stateLock.unlock()
        closeSocket(notify: false)
        connectQueue.async { [weak self] in
            self?.openAndRead(host: h, port: port, gen: gen)
        }
    }

    func disconnect() {
        stateLock.lock()
        userDisconnected = true
        generation += 1
        stateLock.unlock()
        closeSocket(notify: true)
    }

    private func closeSocket(notify: Bool) {
        stateLock.lock()
        let oldFd = fd
        fd = -1
        let wasConnected = _connected
        _connected = false
        _receiverName = ""
        let acks = pendingAcks
        pendingAcks.removeAll()
        stateLock.unlock()
        if oldFd >= 0 {
            shutdown(oldFd, SHUT_RDWR)
            close(oldFd)
        }
        writeLock.lock()
        writeLock.unlock()
        for (_, cb) in acks {
            DispatchQueue.main.async { cb(false) }
        }
        if notify && wasConnected {
            DispatchQueue.main.async { [weak self] in self?.onConnectionChange?(false, "") }
        }
    }

    private func openAndRead(host: String, port: Int, gen: Int) {
        var hints = addrinfo()
        hints.ai_family = AF_INET
        hints.ai_socktype = SOCK_STREAM
        var res: UnsafeMutablePointer<addrinfo>?
        guard getaddrinfo(host, String(port), &hints, &res) == 0, let first = res else {
            return
        }
        defer { freeaddrinfo(first) }
        var sock: Int32 = -1
        var ptr: UnsafeMutablePointer<addrinfo>? = first
        while let ai = ptr {
            let s = socket(ai.pointee.ai_family, ai.pointee.ai_socktype, ai.pointee.ai_protocol)
            if s >= 0 {
                var tv = timeval(tv_sec: 3, tv_usec: 0)
                setsockopt(s, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
                setsockopt(s, SOL_SOCKET, SO_SNDTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
                if Darwin.connect(s, ai.pointee.ai_addr, ai.pointee.ai_addrlen) == 0 {
                    sock = s
                    break
                }
                close(s)
            }
            ptr = ai.pointee.ai_next
        }
        guard sock >= 0 else { return }
        stateLock.lock()
        if gen != generation || userDisconnected {
            stateLock.unlock()
            close(sock)
            return
        }
        fd = sock
        stateLock.unlock()

        // hello
        let hello: [String: Any] = [
            "v": 1, "type": "hello", "role": "scanner", "model": "Tera D5100", "fw": "02.1.04",
            "device": "iPhone"
        ]
        _ = writeJsonLine(hello, to: sock)

        // welcome letto nel loop; il ciclo termina su EOF/errore
        readQueue.async { [weak self] in
            self?.readLoop(sock: sock, gen: gen)
        }
    }

    private func readLoop(sock: Int32, gen: Int) {
        var buffer = Data()
        var chunk = [UInt8](repeating: 0, count: 8192)
        while true {
            let n = recv(sock, &chunk, chunk.count, 0)
            if n <= 0 {
                break
            }
            buffer.append(chunk, count: n)
            while let idx = buffer.firstIndex(of: 0x0A) {
                let lineData = buffer.subdata(in: 0..<idx)
                buffer.removeSubrange(0...idx)
                guard let line = String(data: lineData, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines), !line.isEmpty else { continue }
                handleLine(line, gen: gen)
            }
        }
        stateLock.lock()
        let current = (gen == generation)
        stateLock.unlock()
        if current {
            closeSocket(notify: true)
        }
    }

    private func handleLine(_ line: String, gen: Int) {
        guard let data = line.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data),
              let obj = json as? [String: Any],
              let type = obj["type"] as? String else { return }
        if type == "welcome" {
            let name = (obj["host"] as? String) ?? host
            stateLock.lock()
            guard gen == generation else { stateLock.unlock(); return }
            _connected = true
            _receiverName = name
            stateLock.unlock()
            DispatchQueue.main.async { [weak self] in self?.onConnectionChange?(true, name) }
        } else if type == "ack" {
            let id = (obj["id"] as? String) ?? ""
            let ok = (obj["ok"] as? Bool) ?? true
            stateLock.lock()
            let cb = pendingAcks.removeValue(forKey: id)
            stateLock.unlock()
            if let cb = cb {
                DispatchQueue.main.async { cb(ok) }
            }
        }
    }

    private func writeJsonLine(_ obj: [String: Any], to sock: Int32) -> Bool {
        guard let data = try? JSONSerialization.data(withJSONObject: obj, options: []),
              var line = String(data: data, encoding: .utf8) else { return false }
        line += "\n"
        writeLock.lock()
        defer { writeLock.unlock() }
        let bytes = Array(line.utf8)
        var sent = 0
        while sent < bytes.count {
            let n = bytes.withUnsafeBytes { buf -> Int in
                let base = buf.baseAddress!.advanced(by: sent)
                return Darwin.send(sock, base, bytes.count - sent, 0)
            }
            if n <= 0 { return false }
            sent += n
        }
        return true
    }

    private func sendJsonLine(_ obj: [String: Any]) -> Bool {
        stateLock.lock()
        let sock = fd
        stateLock.unlock()
        guard sock >= 0 else { return false }
        return writeJsonLine(obj, to: sock)
    }

    func sendAwaitingAck(_ message: [String: Any], id: String, timeout: TimeInterval, completion: @escaping (Bool) -> Void) {
        guard isConnected else {
            DispatchQueue.main.async { completion(false) }
            return
        }
        stateLock.lock()
        pendingAcks[id] = completion
        stateLock.unlock()
        DispatchQueue.global().asyncAfter(deadline: .now() + timeout) { [weak self] in
            guard let self = self else { return }
            self.stateLock.lock()
            let cb = self.pendingAcks.removeValue(forKey: id)
            self.stateLock.unlock()
            if let cb = cb {
                DispatchQueue.main.async { cb(false) }
            }
        }
        if !sendJsonLine(message) {
            stateLock.lock()
            let cb = pendingAcks.removeValue(forKey: id)
            stateLock.unlock()
            if let cb = cb {
                DispatchQueue.main.async { cb(false) }
            }
        }
    }

    func sendStatus(mode: String, records: Int, battery: Int) {
        let msg: [String: Any] = [
            "v": 1, "type": "status", "mode": mode, "iface": "2.4g",
            "records": records, "battery": battery, "config": "iOS"
        ]
        _ = sendJsonLine(msg)
    }

    static func hexBytes(_ text: String) -> String {
        text.utf8.map { String(format: "%02X", $0) }.joined()
    }

    /// Ricerca del ricevitore in rete locale via UDP broadcast (bloccante: chiamare da thread di sfondo).
    static func discover(timeout: TimeInterval = 1.6) -> [(host: String, port: Int, name: String)] {
        var results: [(host: String, port: Int, name: String)] = []
        let sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard sock >= 0 else { return results }
        defer { close(sock) }
        var yes: Int32 = 1
        setsockopt(sock, SOL_SOCKET, SO_BROADCAST, &yes, socklen_t(MemoryLayout<Int32>.size))
        var tv = timeval(tv_sec: 0, tv_usec: 200_000)
        setsockopt(sock, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        let msg = Array(discoveryMessage.utf8)
        let targets = ["255.255.255.255", "127.0.0.1"]
        var addr = sockaddr_in()
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = UInt16(discoveryPort).bigEndian
        for target in targets {
            addr.sin_addr.s_addr = inet_addr(target)
            _ = msg.withUnsafeBytes { buf in
                withUnsafePointer(to: &addr) { p in
                    p.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                        sendto(sock, buf.baseAddress, msg.count, 0, sa, socklen_t(MemoryLayout<sockaddr_in>.size))
                    }
                }
            }
        }
        let deadline = Date().addingTimeInterval(timeout)
        var buf = [UInt8](repeating: 0, count: 2048)
        while Date() < deadline {
            var from = sockaddr_in()
            var fromLen = socklen_t(MemoryLayout<sockaddr_in>.size)
            let n = buf.withUnsafeMutableBytes { rawBuf -> Int in
                withUnsafeMutablePointer(to: &from) { p in
                    p.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                        recvfrom(sock, rawBuf.baseAddress, rawBuf.count, 0, sa, &fromLen)
                    }
                }
            }
            if n <= 0 { continue }
            guard let json = try? JSONSerialization.jsonObject(with: Data(buf[0..<n])),
                  let obj = json as? [String: Any],
                  (obj["app"] as? String) == receiverApp else { continue }
            var hostBuf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
            var inAddr = from.sin_addr
            inet_ntop(AF_INET, &inAddr, &hostBuf, socklen_t(INET_ADDRSTRLEN))
            let host = String(cString: hostBuf)
            let port = (obj["port"] as? Int) ?? defaultPort
            let name = (obj["host"] as? String) ?? host
            if !results.contains(where: { $0.host == host && $0.port == port }) {
                results.append((host, port, name))
            }
            if results.count >= 6 { break }
        }
        return results
    }
}
