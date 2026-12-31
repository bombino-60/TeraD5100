import Foundation
import Darwin

struct MagazzinoServer {
    var host: String
    var port: Int
    var name: String
}

struct PhotoLocalItem {
    let rawCode: String
    let description: String
    let dataUrl: String
    let fileName: String
}

struct PhotoSendResult {
    enum Status { case ok, photoExists, itemNotFound, unavailable, error }
    let status: Status
    let message: String
    let itemCode: String
    let itemDescription: String
    let fileName: String
    let overwritten: Bool

    static func unavailable(_ message: String) -> PhotoSendResult {
        PhotoSendResult(status: .unavailable, message: message, itemCode: "", itemDescription: "", fileName: "", overwritten: false)
    }
}

enum PhotoSender {
    static let defaultPort = 48900
    static let discoveryPort = 48901
    static let discoverMessage = "CRIMAG_LETTORE_DISCOVER_V1"
    static let appId = "cri-magazzino"

    private static func ping(host: String, port: Int) -> MagazzinoServer? {
        guard let url = URL(string: "http://\(host):\(port)/api/ping") else { return nil }
        var req = URLRequest(url: url)
        req.timeoutInterval = 1.0
        req.cachePolicy = .reloadIgnoringLocalAndRemoteCacheData
        let sem = DispatchSemaphore(value: 0)
        var server: MagazzinoServer?
        let task = URLSession.shared.dataTask(with: req) { data, _, _ in
            defer { sem.signal() }
            guard let data = data,
                  let json = try? JSONSerialization.jsonObject(with: data),
                  let obj = json as? [String: Any],
                  (obj["app"] as? String) == appId else { return }
            let name = (obj["name"] as? String) ?? host
            server = MagazzinoServer(host: host, port: port, name: name)
        }
        task.resume()
        _ = sem.wait(timeout: .now() + 1.3)
        return server
    }

    static func discover(timeout: TimeInterval = 1.2) -> [MagazzinoServer] {
        var results: [MagazzinoServer] = []
        let sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard sock >= 0 else { return results }
        defer { close(sock) }
        var yes: Int32 = 1
        setsockopt(sock, SOL_SOCKET, SO_BROADCAST, &yes, socklen_t(MemoryLayout<Int32>.size))
        var tv = timeval(tv_sec: 0, tv_usec: 150_000)
        setsockopt(sock, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        let msg = Array(discoverMessage.utf8)
        var addr = sockaddr_in()
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = UInt16(discoveryPort).bigEndian
        addr.sin_addr.s_addr = inet_addr("255.255.255.255")
        _ = msg.withUnsafeBytes { buf in
            withUnsafePointer(to: &addr) { p in
                p.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                    sendto(sock, buf.baseAddress, msg.count, 0, sa, socklen_t(MemoryLayout<sockaddr_in>.size))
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
                  (obj["app"] as? String) == appId else { continue }
            var hostBuf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
            var inAddr = from.sin_addr
            inet_ntop(AF_INET, &inAddr, &hostBuf, socklen_t(INET_ADDRSTRLEN))
            let host = String(cString: hostBuf)
            let port = (obj["port"] as? Int) ?? defaultPort
            let name = (obj["name"] as? String) ?? host
            if !results.contains(where: { $0.host == host && $0.port == port }) {
                results.append(MagazzinoServer(host: host, port: port, name: name))
            }
            if results.count >= 6 { break }
        }
        return results
    }

    static func findServer(hostHint: String) -> MagazzinoServer? {
        let hint = hostHint.trimmingCharacters(in: .whitespacesAndNewlines)
        if !hint.isEmpty, let direct = ping(host: hint, port: defaultPort) {
            return direct
        }
        let found = discover()
        if !found.isEmpty {
            if let same = found.first(where: { $0.host == hint }) { return same }
            return found[0]
        }
        if !hint.isEmpty {
            for p in (defaultPort + 1)...(defaultPort + 9) {
                if let s = ping(host: hint, port: p) { return s }
            }
        }
        return nil
    }

    static func send(hostHint: String, rawCode: String, description: String, dataUrl: String, overwrite: Bool) -> PhotoSendResult {
        guard let srv = findServer(hostHint: hostHint) else {
            return .unavailable("Magazzino non raggiungibile: verifica la Wi-Fi e attiva \"Telefono come lettore\" in CRI Magazzino sul PC.")
        }
        return sendToServer(srv, rawCode: rawCode, description: description, dataUrl: dataUrl, overwrite: overwrite)
    }

    static func sendToServer(_ srv: MagazzinoServer, rawCode: String, description: String, dataUrl: String, overwrite: Bool) -> PhotoSendResult {
        guard let url = URL(string: "http://\(srv.host):\(srv.port)/api/tera-photo") else {
            return PhotoSendResult(status: .error, message: "URL Magazzino non valido.", itemCode: "", itemDescription: "", fileName: "", overwritten: false)
        }
        let body: [String: Any] = ["code": rawCode, "name": description, "dataUrl": dataUrl, "overwrite": overwrite]
        guard let bodyData = try? JSONSerialization.data(withJSONObject: body) else {
            return PhotoSendResult(status: .error, message: "Foto non valida.", itemCode: "", itemDescription: "", fileName: "", overwritten: false)
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 25
        req.cachePolicy = .reloadIgnoringLocalAndRemoteCacheData
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.httpBody = bodyData
        let sem = DispatchSemaphore(value: 0)
        var status = 0
        var responseData: Data?
        let task = URLSession.shared.dataTask(with: req) { data, response, _ in
            defer { sem.signal() }
            status = (response as? HTTPURLResponse)?.statusCode ?? 0
            responseData = data
        }
        task.resume()
        _ = sem.wait(timeout: .now() + 30)
        if status == 0 {
            return ImageError.unavailable
        }
        var obj: [String: Any] = [:]
        if let d = responseData, let json = try? JSONSerialization.jsonObject(with: d), let m = json as? [String: Any] {
            obj = m
        }
        let ok = (obj["ok"] as? Bool) ?? false
        let code = (obj["code"] as? String) ?? ""
        let message = (obj["message"] as? String) ?? ""
        let data = (obj["data"] as? [String: Any]) ?? [:]
        let itemCode = (data["code"] as? String) ?? ""
        let itemDesc = (data["description"] as? String) ?? ""
        let fileName = (data["fileName"] as? String) ?? ""
        let overwritten = (data["overwritten"] as? Bool) ?? false
        if status >= 200 && status < 300 && ok {
            return PhotoSendResult(status: .ok, message: message, itemCode: itemCode, itemDescription: itemDesc, fileName: fileName, overwritten: overwritten)
        }
        if status == 409 || code == "PHOTO_EXISTS" {
            return PhotoSendResult(status: .photoExists, message: message, itemCode: itemCode, itemDescription: itemDesc, fileName: fileName, overwritten: false)
        }
        if status == 404 || code == "ITEM_NOT_FOUND" {
            return PhotoSendResult(status: .itemNotFound, message: message, itemCode: itemCode, itemDescription: itemDesc, fileName: fileName, overwritten: false)
        }
        if status == 423 || code == "SESSION_LOCKED" {
            return PhotoSendResult(status: .unavailable, message: message.isEmpty ? "Magazzino non disponibile." : message, itemCode: itemCode, itemDescription: itemDesc, fileName: fileName, overwritten: false)
        }
        let msg = message.isEmpty ? "Invio non riuscito (HTTP \(status))." : message
        return PhotoSendResult(status: .error, message: msg, itemCode: itemCode, itemDescription: itemDesc, fileName: fileName, overwritten: false)
    }

    private enum ImageError {
        static let unavailable = PhotoSendResult(
            status: .unavailable,
            message: "Magazzino non disponibile.",
            itemCode: "", itemDescription: "", fileName: "", overwritten: false
        )
    }

    static func collectMemoryPhotos(engine: TeraEngine) -> [PhotoLocalItem] {
        var seen = Set<String>()
        var out: [PhotoLocalItem] = []
        for rec in engine.records {
            let name = GS1Parser.photoFileName(for: rec.raw)
            if seen.contains(name) { continue }
            guard let dataUrl = PhotoStore.internalDataUrl(for: rec.raw) else { continue }
            seen.insert(name)
            out.append(PhotoLocalItem(rawCode: rec.raw, description: engine.recordDescription(rec), dataUrl: dataUrl, fileName: name))
        }
        return out
    }
}
