import Foundation
import SwiftUI
import AVFoundation

struct AppAlert: Identifiable {
    let id = UUID()
    let title: String
    let message: String
    let primaryTitle: String
    let primaryAction: (() -> Void)?
    let secondaryTitle: String?
    let secondaryAction: (() -> Void)?
}

private final class BatchProgress {
    let total: Int
    var sent = 0
    var overwritten = 0
    var alreadyPresent = 0
    var notSent = 0
    var details: [String] = []
    var note = ""
    init(total: Int) { self.total = total }
}

private struct BatchConflict {
    let photo: PhotoLocalItem
    let firstResult: PhotoSendResult
}

final class AppModel: ObservableObject {
    let engine = TeraEngine()
    let camera = CameraController()
    let link = LinkClient()

    @Published var records: [MemoryRecord] = []
    @Published var mode: String = "storage"
    @Published var history: [HistoryEntry] = []
    @Published var scanActive = false
    @Published var linkConnected = false
    @Published var receiverName = ""
    @Published var host = ""
    @Published var port = 51700
    @Published var statusMessage = ""
    @Published var alert: AppAlert?
    @Published var batchBusy = false
    @Published var connectionInfo = "Non collegato"

    private var txCounter = 0
    private var reconnectTimer: Timer?
    private var busyConnecting = false
    private var lastConnectAttempt = Date.distantPast

    init() {
        syncFromEngine()
        camera.onCodeScanned = { [weak self] code, format in
            self?.handleScanned(code: code, format: format)
        }
        link.onConnectionChange = { [weak self] connected, name in
            guard let self = self else { return }
            self.linkConnected = connected
            self.receiverName = name
            if connected {
                self.connectionInfo = "Collegato · \(name)"
                self.sendStatus()
            } else {
                self.connectionInfo = "Non collegato"
            }
        }
        let savedHost = engine.host
        let savedPort = engine.port
        if !savedHost.isEmpty {
            link.connect(host: savedHost, port: savedPort)
        }
        camera.prepare()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { [weak self] in
            if let self = self, self.engine.host.isEmpty { self.discoverAndConnect(silent: true) }
        }
        reconnectTimer = Timer.scheduledTimer(withTimeInterval: 5.0, repeats: true) { [weak self] _ in
            self?.retryConnectionIfNeeded()
        }
    }

    deinit {
        reconnectTimer?.invalidate()
        link.disconnect()
        camera.stop()
    }

    func syncFromEngine() {
        records = engine.records
        mode = engine.mode
        history = engine.history
        host = engine.host
        port = engine.port
    }

    private func sendStatus() {
        link.sendStatus(mode: engine.mode, records: engine.records.count, battery: 100)
    }

    private func retryConnectionIfNeeded() {
        if linkConnected || busyConnecting { return }
        if Date().timeIntervalSince(lastConnectAttempt) < 4.5 { return }
        if !engine.host.isEmpty {
            lastConnectAttempt = Date()
            link.connect(host: engine.host, port: engine.port)
        } else if Date().timeIntervalSince(lastConnectAttempt) > 8.0 {
            discoverAndConnect(silent: true)
        }
    }

    func connect(to newHost: String, port newPort: Int) {
        let h = newHost.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !h.isEmpty, newPort > 0, newPort < 65536 else {
            statusMessage = "Indirizzo o porta non validi."
            return
        }
        engine.setEndpoint(host: h, port: newPort)
        syncFromEngine()
        lastConnectAttempt = Date()
        link.connect(host: h, port: newPort)
    }

    func discoverAndConnect(silent: Bool) {
        if busyConnecting { return }
        busyConnecting = true
        lastConnectAttempt = Date()
        if !silent { statusMessage = "Ricerca del ricevitore in rete..." }
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let found = LinkClient.discover(timeout: 1.6)
            DispatchQueue.main.async {
                guard let self = self else { return }
                self.busyConnecting = false
                if let first = found.first {
                    self.engine.setEndpoint(host: first.host, port: first.port)
                    self.syncFromEngine()
                    self.link.connect(host: first.host, port: first.port)
                    self.connectionInfo = "Collegamento a \(first.name)..."
                } else if !silent {
                    self.statusMessage = "Nessun ricevitore trovato in rete."
                    self.connectionInfo = "Non collegato"
                }
            }
        }
    }

    func disconnectLink() {
        link.disconnect()
        linkConnected = false
        connectionInfo = "Non collegato"
    }

    // MARK: - Scansione e elaborazione codici

    func toggleScan() {
        if scanActive {
            scanActive = false
            return
        }
        if camera.errorText == "Permesso fotocamera necessario." {
            camera.prepare()
        }
        camera.prepare()
        scanActive = true
        statusMessage = "Scansione attiva: inquadra il codice."
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
    }

    func handleScanned(code: String, format: String) {
        guard scanActive else { return }
        scanActive = false
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        processCode(rawInput: code, format: format)
    }

    func simulateRead(_ code: String) {
        processCode(rawInput: code, format: "MANUAL")
    }

    private func processCode(rawInput: String, format: String) {
        let outcome = engine.process(rawInput: rawInput, format: format)
        syncFromEngine()
        let nowMs = Date().timeIntervalSince1970 * 1000.0
        let wireText = outcome.wire ?? ""

        switch outcome.kind {
        case .stored:
            engine.addHistory(HistoryEntry(time: nowMs, status: outcome.status, label: outcome.label, raw: outcome.raw, wireText: wireText, message: outcome.message))
            syncFromEngine()
            statusMessage = outcome.message
            UINotificationFeedbackGenerator().notificationOccurred(.success)
        case .config, .ignored:
            engine.addHistory(HistoryEntry(time: nowMs, status: outcome.status, label: outcome.label, raw: outcome.raw, wireText: wireText, message: outcome.message))
            syncFromEngine()
            statusMessage = outcome.message
            if outcome.modeChanged { sendStatus() }
        case .clear:
            PhotoStore.deleteAll()
            engine.addHistory(HistoryEntry(time: nowMs, status: outcome.status, label: outcome.label, raw: outcome.raw, wireText: wireText, message: outcome.message))
            syncFromEngine()
            statusMessage = outcome.message
        case .upload:
            if let items = outcome.items, !items.isEmpty {
                sendUploadItems(items)
            }
        case .realtime:
            let formatOutcome = outcome
            let entry = HistoryEntry(time: nowMs, status: "PENDING", label: formatOutcome.label, raw: formatOutcome.raw, wireText: wireText, message: formatOutcome.message)
            engine.addHistory(entry)
            syncFromEngine()
            sendRealtime(outcome: formatOutcome, entryID: entry.id, nowMs: nowMs)
        }
    }

    private func updateHistory(id: UUID, status: String, message: String? = nil) {
        if let idx = engine.history.firstIndex(where: { $0.id == id }) {
            engine.history[idx].status = status
            if let message = message { engine.history[idx].message = message }
            engine.persist()
            syncFromEngine()
        }
    }

    private func messageId() -> String {
        txCounter += 1
        return "tx\(txCounter)"
    }

    private func sendRealtime(outcome: ProcessOutcome, entryID: UUID, nowMs: Double) {
        guard let wire = outcome.wire else { return }
        let id = messageId()
        let msg: [String: Any] = [
            "v": 1, "id": id, "ts": nowMs, "type": "scan", "source": "data", "iface": "2.4g",
            "format": outcome.format, "raw": outcome.raw, "wire": wire,
            "wireHex": LinkClient.hexBytes(wire), "command": ""
        ]
        link.sendAwaitingAck(msg, id: id, timeout: 4.0) { [weak self] ok in
            self?.updateHistory(id: entryID, status: ok ? "DELIVERED" : "FAILED", message: ok ? "Trasmesso al PC." : "Ricevitore non collegato o nessuna risposta.")
            self?.statusMessage = ok ? "Codice trasmesso al PC." : "Trasmissione non riuscita: ricevitore non collegato."
        }
    }

    func sendAllToPc() {
        let items = engine.uploadItems()
        if items.isEmpty {
            alert = AppAlert(title: "Memoria vuota", message: "Nessun codice da inviare al PC.", primaryTitle: "OK", primaryAction: nil, secondaryTitle: nil, secondaryAction: nil)
            return
        }
        sendUploadItems(items)
    }

    private func sendUploadItems(_ items: [WireItem]) {
        if batchBusy { return }
        batchBusy = true
        var wireItems: [[String: Any]] = []
        var codesSent = 0
        for item in items {
            let copies = TeraEngine.transmissionCopies(item)
            for c in 0..<copies {
                var label = item.label
                if copies > 1 { label += " (\(c + 1)/\(copies))" }
                wireItems.append([
                    "format": item.format, "raw": item.raw, "wire": item.wire,
                    "wireHex": LinkClient.hexBytes(item.wire), "ts": item.time, "label": label
                ])
            }
            codesSent += copies
        }
        let id = messageId()
        let msg: [String: Any] = [
            "v": 1, "id": id, "ts": Date().timeIntervalSince1970 * 1000.0, "type": "batch",
            "source": "memory", "iface": "2.4g", "items": wireItems
        ]
        let chars = wireItems.reduce(0) { $0 + ((($1["wire"] as? String) ?? "").count) }
        let timeout = max(3.0, 1.5 + Double(chars) * 0.012 + 1.0)
        link.sendAwaitingAck(msg, id: id, timeout: timeout) { [weak self] ok in
            guard let self = self else { return }
            self.batchBusy = false
            if ok {
                self.engine.addHistory(HistoryEntry(time: Date().timeIntervalSince1970 * 1000.0, status: "DELIVERED", label: "Carica tutti i codici", raw: "", wireText: "\(wireItems.count) record", message: "Codici inviati al PC."))
                self.syncFromEngine()
                self.statusMessage = "Codici inviati al PC."
                self.startBatchPhotoSync(codesSent: codesSent)
            } else {
                self.engine.addHistory(HistoryEntry(time: Date().timeIntervalSince1970 * 1000.0, status: "FAILED", label: "Carica tutti i codici", raw: "", wireText: "", message: "Ricevitore non collegato."))
                self.syncFromEngine()
                self.alert = AppAlert(title: "Invio non riuscito", message: "Collega il ricevitore TeraD5100e e riprova.", primaryTitle: "OK", primaryAction: nil, secondaryTitle: nil, secondaryAction: nil)
            }
        }
    }

    // MARK: - Foto (invio singolo e batch)

    private var hostHint: String {
        !engine.host.isEmpty ? engine.host : host
    }

    func uploadSinglePhoto(rawCode: String, dataUrl: String, overwrite: Bool, completion: @escaping (PhotoSendResult) -> Void) {
        let hint = hostHint
        DispatchQueue.global(qos: .userInitiated).async {
            let res = PhotoSender.send(hostHint: hint, rawCode: rawCode, dataUrl: dataUrl, overwrite: overwrite)
            DispatchQueue.main.async { completion(res) }
        }
    }

    func savePhotoLocally(rawCode: String, dataUrl: String, completion: @escaping (String?) -> Void) {
        DispatchQueue.global(qos: .userInitiated).async {
            let path = PhotoStore.saveLocal(raw: rawCode, dataUrl: dataUrl)
            DispatchQueue.main.async { completion(path) }
        }
    }

    private func startBatchPhotoSync(codesSent: Int) {
        let photos = PhotoSender.collectMemoryPhotos(engine: engine)
        if photos.isEmpty { return }
        let hint = hostHint
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let srv = PhotoSender.findServer(hostHint: hint)
            let progress = BatchProgress(total: photos.count)
            if srv == nil {
                progress.notSent = photos.count
                progress.note = "Magazzino non raggiungibile: le foto restano sul telefono."
                DispatchQueue.main.async { self?.showBatchSummary(codesSent: codesSent, progress: progress) }
                return
            }
            guard let srv = srv else { return }
            var conflicts: [BatchConflict] = []
            var stop = false
            for photo in photos {
                if stop { progress.notSent += 1; continue }
                let r = PhotoSender.sendToServer(srv, rawCode: photo.rawCode, dataUrl: photo.dataUrl, overwrite: false)
                switch r.status {
                case .ok: progress.sent += 1
                case .photoExists: conflicts.append(BatchConflict(photo: photo, firstResult: r))
                case .itemNotFound:
                    progress.notSent += 1
                    progress.details.append("\(photo.fileName): articolo non trovato in Magazzino")
                case .unavailable:
                    progress.notSent += 1
                    progress.note = r.message
                    stop = true
                case .error:
                    progress.notSent += 1
                    progress.details.append("\(photo.fileName): \(r.message)")
                }
            }
            DispatchQueue.main.async {
                guard let self = self else { return }
                if !conflicts.isEmpty {
                    self.showBatchConflicts(codesSent: codesSent, progress: progress, conflicts: conflicts, srv: srv)
                } else {
                    self.showBatchSummary(codesSent: codesSent, progress: progress)
                }
            }
        }
    }

    private func showBatchConflicts(codesSent: Int, progress: BatchProgress, conflicts: [BatchConflict], srv: MagazzinoServer) {
        var lines: [String] = []
        lines.append(conflicts.count == 1 ? "1 articolo ha gia' una foto in magazzino:" : "\(conflicts.count) articoli hanno gia' una foto in magazzino:")
        for c in conflicts.prefix(8) {
            let code = c.firstResult.itemCode.isEmpty ? c.photo.fileName : c.firstResult.itemCode
            let desc = c.firstResult.itemDescription
            lines.append("• " + code + (desc.isEmpty ? "" : " - " + desc))
        }
        if conflicts.count > 8 { lines.append("• e altri \(conflicts.count - 8)") }
        lines.append("")
        lines.append("Vuoi sovrascriverle tutte con le nuove foto?")
        alert = AppAlert(
            title: "Foto gia' presenti",
            message: lines.joined(separator: "\n"),
            primaryTitle: "Sovrascrivi tutte",
            primaryAction: { [weak self] in
                self?.startBatchOverwrite(codesSent: codesSent, progress: progress, conflicts: conflicts, srv: srv)
            },
            secondaryTitle: "Mantieni esistenti",
            secondaryAction: { [weak self] in
                progress.alreadyPresent += conflicts.count
                self?.showBatchSummary(codesSent: codesSent, progress: progress)
            }
        )
    }

    private func startBatchOverwrite(codesSent: Int, progress: BatchProgress, conflicts: [BatchConflict], srv: MagazzinoServer) {
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            var stop = false
            for c in conflicts {
                if stop { progress.notSent += 1; continue }
                let r = PhotoSender.sendToServer(srv, rawCode: c.photo.rawCode, dataUrl: c.photo.dataUrl, overwrite: true)
                switch r.status {
                case .ok:
                    progress.sent += 1
                    progress.overwritten += 1
                case .photoExists:
                    progress.alreadyPresent += 1
                case .itemNotFound:
                    progress.notSent += 1
                    progress.details.append("\(c.photo.fileName): articolo non trovato in Magazzino")
                case .unavailable:
                    progress.notSent += 1
                    progress.note = r.message
                    stop = true
                case .error:
                    progress.notSent += 1
                    progress.details.append("\(c.photo.fileName): \(r.message)")
                }
            }
            DispatchQueue.main.async { self?.showBatchSummary(codesSent: codesSent, progress: progress) }
        }
    }

    private func showBatchSummary(codesSent: Int, progress: BatchProgress) {
        var lines: [String] = []
        lines.append("Codici inviati al PC: \(codesSent)")
        var sentLine = "Foto inviate: \(progress.sent)"
        if progress.overwritten > 0 { sentLine += " (sostituite: \(progress.overwritten))" }
        lines.append(sentLine)
        lines.append("Foto gia' presenti (non sostituite): \(progress.alreadyPresent)")
        lines.append("Foto non inviate: \(progress.notSent)")
        if !progress.note.isEmpty { lines.append(progress.note) }
        if !progress.details.isEmpty {
            lines.append("")
            lines.append("Dettagli:")
            for d in progress.details.prefix(8) { lines.append("• " + d) }
            if progress.details.count > 8 { lines.append("• e altri \(progress.details.count - 8)") }
        }
        if progress.notSent > 0 { lines.append(""); lines.append("Le foto non inviate restano sul telefono.") }
        alert = AppAlert(title: "Invio al PC completato", message: lines.joined(separator: "\n"), primaryTitle: "OK", primaryAction: nil, secondaryTitle: nil, secondaryAction: nil)
        if progress.sent > 0 { UINotificationFeedbackGenerator().notificationOccurred(.success) }
    }

    // MARK: - MEMORIA / modalità / foto locali

    func toggleMode() {
        let nextCode = engine.mode == "storage" ? "%%SpecCode10" : "%%SpecCode11"
        let o = engine.process(rawInput: nextCode, format: "MANUAL")
        syncFromEngine()
        statusMessage = o.message
        sendStatus()
    }

    func removeRecord(_ rec: MemoryRecord) {
        let fileName = GS1Parser.photoFileName(for: rec.raw)
        guard let removed = engine.removeRecord(id: rec.id) else { return }
        let stillUsed = engine.records.contains { GS1Parser.photoFileName(for: $0.raw) == fileName }
        if !stillUsed {
            PhotoStore.deleteInternal(raw: removed.raw)
            PhotoStore.deleteLocal(raw: removed.raw)
        }
        syncFromEngine()
    }

    func clearMemory() {
        engine.clearMemory()
        PhotoStore.deleteAll()
        syncFromEngine()
        statusMessage = "Memoria svuotata."
    }

    func clearHistory() {
        engine.clearHistory()
        syncFromEngine()
    }

    func saveRecordEdits(recordID: UUID, quantity: Int, description: String, lot: String, productionIso: String, expiryIso: String, parsed: Gs1ParsedResult) {
        engine.updateRecord(id: recordID, quantity: quantity, description: description, lot: lot, productionIso: productionIso, expiryIso: expiryIso, parsed: parsed)
        syncFromEngine()
    }

    func setRecordDescription(recordID: UUID, description: String) {
        engine.setDescription(recordID: recordID, description: description)
        syncFromEngine()
    }

    func removeInternalPhoto(raw: String) {
        PhotoStore.deleteInternal(raw: raw)
        PhotoStore.deleteLocal(raw: raw)
    }
}
