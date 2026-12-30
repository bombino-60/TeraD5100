import Foundation

// MARK: - GS1 / UDI parser

struct Gs1Field: Codable, Equatable {
    let ai: String
    let value: String
}

struct Gs1ParsedResult {
    var isGs1 = false
    var gtin = ""
    var lot = ""
    var productionDate = "" // ISO YYYY-MM-DD
    var expiryDate = ""     // ISO YYYY-MM-DD
    var quantity = ""
    var fields: [Gs1Field] = []
}

enum DateUtil {
    static func isoToDisplay(_ iso: String) -> String {
        let p = iso.split(separator: "-").map(String.init)
        guard p.count == 3, p[0].count == 4, p[1].count == 2, p[2].count == 2 else { return "" }
        return "\(p[2])/\(p[1])/\(p[0])"
    }

    static func isValidIso(_ s: String) -> Bool {
        let parts = s.split(separator: "-", omittingEmptySubsequences: false).map(String.init)
        guard parts.count == 3, parts[0].count == 4, parts[1].count == 2, parts[2].count == 2,
              let y = Int(parts[0]), let m = Int(parts[1]), let d = Int(parts[2]) else { return false }
        if y < 1900 || y > 2200 || m < 1 || m > 12 || d < 1 { return false }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0) ?? TimeZone.current
        let comps = DateComponents(year: y, month: m)
        guard let date = cal.date(from: comps), let range = cal.range(of: .day, in: .month, for: date) else { return false }
        return d <= range.count
    }

    /// "" se vuoto, ISO YYYY-MM-DD se valida, nil se non valida.
    static func displayToIso(_ input: String) -> String? {
        let s = input.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty { return "" }
        let parts = s.split(whereSeparator: { $0 == "/" || $0 == "-" }).map(String.init)
        if s.contains("/") {
            guard parts.count == 3, parts[0].count == 2, parts[1].count == 2, parts[2].count == 4 else { return nil }
            let iso = "\(parts[2])-\(parts[1])-\(parts[0])"
            return isValidIso(iso) ? iso : nil
        }
        return isValidIso(s) ? s : nil
    }
}

enum GS1Parser {
    static let gs: Character = "\u{1D}"
    static let fixedAIs: [String: Int] = [
        "00": 18, "01": 14, "02": 14, "11": 6, "12": 6, "13": 6, "15": 6, "16": 6, "17": 6, "20": 2,
        "410": 13, "411": 13, "412": 13, "413": 13, "414": 13, "415": 13, "416": 13, "417": 13, "422": 3
    ]
    static let variableAIs: [String: Int] = [
        "10": 20, "21": 20, "22": 29, "30": 8, "37": 8, "240": 30, "241": 30, "400": 30, "420": 20, "421": 15,
        "90": 30, "91": 90, "92": 90, "93": 90, "94": 90, "95": 90, "96": 90, "97": 90, "98": 90, "99": 90
    ]

    static func aiInfo(_ ai: String) -> (fixed: Bool, length: Int)? {
        if let l = fixedAIs[ai] { return (true, l) }
        if let l = variableAIs[ai] { return (false, l) }
        return nil
    }

    static func parseDateYYMMDD(_ yymmdd: String) -> String? {
        guard yymmdd.count == 6, yymmdd.allSatisfy({ $0.isNumber }) else { return nil }
        let chars = Array(yymmdd)
        guard let yy = Int(String(chars[0...1])), let mm = Int(String(chars[2...3])), let dd = Int(String(chars[4...5])) else { return nil }
        if mm < 1 || mm > 12 { return nil }
        let year = yy >= 50 ? 1900 + yy : 2000 + yy
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0) ?? TimeZone.current
        guard let first = cal.date(from: DateComponents(year: year, month: mm, day: 1)),
              let range = cal.range(of: .day, in: .month, for: first) else { return nil }
        let day = dd == 0 ? range.count : dd
        if day < 1 || day > range.count { return nil }
        return String(format: "%04d-%02d-%02d", year, mm, day)
    }

    private struct RawField { let ai: String; let value: String }

    private static func parseSerializedFields(_ input: String) -> [RawField] {
        let chars = Array(input)
        var pos = 0
        var out: [RawField] = []
        var guardCount = 0
        while pos < chars.count && guardCount < 128 {
            guardCount += 1
            if chars[pos] == gs { pos += 1; continue }
            var found: (String, Bool, Int)? = nil
            for len in [4, 3, 2] {
                if pos + len > chars.count { continue }
                let ai = String(chars[pos..<(pos + len)])
                if let info = aiInfo(ai) {
                    found = (ai, info.fixed, info.length)
                    break
                }
            }
            guard let (ai, fixed, len) = found else { pos += 1; continue }
            pos += ai.count
            let value: String
            if fixed {
                let end = min(chars.count, pos + len)
                value = String(chars[pos..<end])
                pos = end
            } else {
                var end = pos
                while end < chars.count && chars[end] != gs { end += 1 }
                value = String(chars[pos..<end])
                pos = end
            }
            out.append(RawField(ai: ai, value: value.trimmingCharacters(in: .whitespacesAndNewlines)))
        }
        return out
    }

    private static func parseHriFields(_ input: String) -> [RawField] {
        let pattern = "\\((\\d{1,4})\\)"
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        let ns = input as NSString
        let matches = regex.matches(in: input, range: NSRange(location: 0, length: ns.length))
        var out: [RawField] = []
        for (i, m) in matches.enumerated() {
            let ai = ns.substring(with: m.range(at: 1))
            let start = m.range.location + m.range.length
            let end = i + 1 < matches.count ? matches[i + 1].range.location : ns.length
            guard start <= end else { continue }
            let value = ns.substring(with: NSRange(location: start, length: end - start)).trimmingCharacters(in: .whitespacesAndNewlines)
            out.append(RawField(ai: ai, value: value))
        }
        return out
    }

    static func parse(_ code: String) -> Gs1ParsedResult {
        var result = Gs1ParsedResult()
        var s = code.replacingOccurrences(of: "\r", with: "").replacingOccurrences(of: "\n", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
        if s.count >= 3 && s.hasPrefix("]") {
            let idx = s.index(s.startIndex, offsetBy: 3)
            s = String(s[idx...]).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        while s.hasPrefix(String(gs)) { s.removeFirst() }
        if s.isEmpty { return result }

        let fields: [RawField]
        if s.hasPrefix("(") && s.contains(")") {
            fields = parseHriFields(s)
        } else {
            fields = parseSerializedFields(s)
        }
        guard !fields.isEmpty else { return result }
        result.fields = fields.map { Gs1Field(ai: $0.ai, value: $0.value) }
        result.isGs1 = true
        var prodRaw = ""
        var expRaw = ""
        for f in fields {
            switch f.ai {
            case "01", "02":
                if result.gtin.isEmpty && !f.value.isEmpty { result.gtin = f.value }
            case "10":
                if result.lot.isEmpty { result.lot = f.value }
            case "11":
                if prodRaw.isEmpty { prodRaw = f.value }
            case "17":
                if expRaw.isEmpty { expRaw = f.value }
            case "37":
                if result.quantity.isEmpty && !f.value.isEmpty && f.value.allSatisfy({ $0.isNumber }) { result.quantity = f.value }
            case "30":
                if result.quantity.isEmpty && !f.value.isEmpty && f.value.allSatisfy({ $0.isNumber }) { result.quantity = f.value }
            default:
                break
            }
        }
        if !prodRaw.isEmpty, let iso = parseDateYYMMDD(prodRaw) { result.productionDate = iso }
        if !expRaw.isEmpty, let iso = parseDateYYMMDD(expRaw) { result.expiryDate = iso }
        if result.productionDate.isEmpty && !result.lot.isEmpty {
            if let m = result.lot.range(of: "^(\\d{6})[-/._ ]+(.+)$", options: .regularExpression) {
                let matched = String(result.lot[m])
                let comps = matched.split(whereSeparator: { "-/._ ".contains($0) }).map(String.init)
                if let first = comps.first, let restStart = matched.range(of: first)?.upperBound {
                    let rest = String(matched[restStart...]).trimmingCharacters(in: CharacterSet(charactersIn: "-/._ "))
                    if let iso = parseDateYYMMDD(first), !rest.isEmpty {
                        result.productionDate = iso
                        result.lot = rest
                    }
                }
            }
        }
        return result
    }

    static func quantity(_ code: String) -> String {
        parse(code).quantity
    }

    static func setQuantity(_ code: String, _ qty: Int) -> String {
        let q = max(1, min(999999, qty))
        let parsed = parse(code)
        if !parsed.isGs1 || parsed.fields.isEmpty { return code }
        let s = code.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("(") {
            let pattern = "\\(37\\)[0-9]+"
            if let regex = try? NSRegularExpression(pattern: pattern) {
                let ns = s as NSString
                let range = NSRange(location: 0, length: ns.length)
                if regex.firstMatch(in: s, range: range) != nil {
                    return regex.stringByReplacingMatches(in: s, range: range, withTemplate: "(37)\(q)")
                }
            }
            return s + "(37)\(q)"
        }
        // Formato concatenato: sostituisce AI 37 se presente, altrimenti lo accoda.
        let chars = Array(s)
        var pos = 0
        var lastWasVariable = false
        var guardCount = 0
        while pos < chars.count && guardCount < 128 {
            guardCount += 1
            if chars[pos] == gs { pos += 1; continue }
            var found: (String, Bool, Int)? = nil
            for len in [4, 3, 2] {
                if pos + len > chars.count { continue }
                let ai = String(chars[pos..<(pos + len)])
                if let info = aiInfo(ai) { found = (ai, info.fixed, info.length); break }
            }
            guard let (ai, fixed, len) = found else { pos += 1; continue }
            let aiStart = pos
            pos += ai.count
            if fixed {
                let end = min(chars.count, pos + len)
                if ai == "37" {
                    return String(chars[0..<aiStart]) + "37\(q)" + String(chars[end...])
                }
                pos = end
                lastWasVariable = false
            } else {
                var end = pos
                while end < chars.count && chars[end] != gs { end += 1 }
                let val = String(chars[pos..<end])
                if ai == "37" {
                    return String(chars[0..<pos]) + "\(q)" + String(chars[end...])
                }
                if ai == "10" || ai == "21" || ai == "30" {
                    // AI 37 è a lunghezza variabile: se il valore contiene una coda 37<numero>, la sostituisce.
                    if ai == "37" || (ai == "10" && val.range(of: "37\\d{1,8}$", options: .regularExpression) != nil) {
                        // gestito sopra per 37; per 10 si lascia il lotto intatto e si accoda con GS
                    }
                }
                pos = end
                lastWasVariable = true
            }
        }
        let base = s.hasSuffix(String(gs)) ? String(s.dropLast()) : s
        return base + (lastWasVariable ? String(gs) : "") + "37\(q)"
    }

    static let descriptionDelimiter = "**"

    static func parseEmbeddedDescription(_ input: String) -> (code: String, description: String) {
        let src = input
        var code = ""
        var desc = ""
        var i = src.startIndex
        while i < src.endIndex {
            if let start = src.range(of: descriptionDelimiter, range: i..<src.endIndex) {
                if let end = src.range(of: descriptionDelimiter, range: start.upperBound..<src.endIndex) {
                    code += String(src[i..<start.lowerBound])
                    let inner = String(src[start.upperBound..<end.lowerBound]).trimmingCharacters(in: .whitespacesAndNewlines)
                    if !inner.isEmpty {
                        desc = inner.count > 200 ? String(inner.prefix(200)) : inner
                    }
                    i = end.upperBound
                } else {
                    code += String(src[i...])
                    break
                }
            } else {
                code += String(src[i...])
                break
            }
        }
        return (code, desc)
    }

    static func productKey(_ raw: String) -> String {
        let clean = parseEmbeddedDescription(raw).code
        let p = parse(clean)
        if p.isGs1 && !p.gtin.isEmpty { return "GTIN:" + p.gtin }
        return clean.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func metadataMarker(lot: String, expiryIso: String, productionIso: String) -> String {
        var parts: [String] = []
        let l = lot.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "|", with: "/")
            .replacingOccurrences(of: "{", with: "")
            .replacingOccurrences(of: "}", with: "")
        if !l.isEmpty { parts.append("L:" + String(l.prefix(40))) }
        if DateUtil.isValidIso(productionIso) {
            let p = productionIso
            parts.append("P:" + p.dropFirst(2).replacingOccurrences(of: "-", with: ""))
        }
        if DateUtil.isValidIso(expiryIso) {
            let e = expiryIso
            parts.append("S:" + e.dropFirst(2).replacingOccurrences(of: "-", with: ""))
        }
        return parts.isEmpty ? "" : "{" + parts.joined(separator: "|") + "}"
    }

    static func formatWire(raw: String, description: String, lot: String, productionIso: String, expiryIso: String) -> String {
        var suffix = metadataMarker(lot: lot, expiryIso: expiryIso, productionIso: productionIso)
        let d = String(description.trimmingCharacters(in: .whitespacesAndNewlines).prefix(200))
        if !d.isEmpty { suffix += "**" + d + "**" }
        return raw + suffix + "\r\n"
    }

    static func sanitizedFileBase(_ code: String) -> String {
        let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789._-")
        var out = ""
        for scalar in code.unicodeScalars {
            if allowed.contains(scalar) { out.unicodeScalars.append(scalar) } else { out.append("_") }
        }
        while out.hasPrefix(".") { out.removeFirst() }
        if out.count > 100 { out = String(out.prefix(100)) }
        return out.isEmpty ? "foto" : out
    }

    static func photoFileName(for raw: String) -> String {
        let parsed = parse(parseEmbeddedDescription(raw).code)
        let base = parsed.isGs1 && !parsed.gtin.isEmpty ? parsed.gtin : parseEmbeddedDescription(raw).code
        return sanitizedFileBase(base.trimmingCharacters(in: .whitespacesAndNewlines)) + ".jpg"
    }
}

// MARK: - Models & engine

struct MemoryRecord: Codable, Identifiable {
    var id = UUID()
    var raw: String
    var format: String
    var time: Double
    var quantity: Int = 1
    var descriptionText: String = ""
    var lotCode: String = ""
    var expiryDate: String = ""
    var productionDate: String = ""
}

struct HistoryEntry: Codable, Identifiable {
    var id = UUID()
    var time: Double
    var status: String
    var label: String
    var raw: String
    var wireText: String
    var message: String = ""
}

struct WireItem {
    let raw: String
    let format: String
    let wire: String
    let time: Double
    let label: String
    let quantity: Int
}

enum ProcessKind { case stored, realtime, upload, clear, config, ignored }

struct ProcessOutcome {
    var kind: ProcessKind
    var label: String = ""
    var message: String = ""
    var raw: String = ""
    var format: String = ""
    var wire: String? = nil
    var items: [WireItem]? = nil
    var status: String = "CONFIG"
    var cleared: Bool = false
    var modeChanged: Bool = false
    var records: Int = 0
}

private struct PersistedState: Codable {
    var mode: String = "storage"
    var records: [MemoryRecord] = []
    var descriptions: [String: String] = [:]
    var history: [HistoryEntry] = []
    var host: String = ""
    var port: Int = 51700
}

final class TeraEngine {
    static let historyMax = 40
    private static let storageKey = "terad5100e_state_v1"

    private(set) var mode: String
    private(set) var records: [MemoryRecord]
    private(set) var descriptions: [String: String]
    private(set) var history: [HistoryEntry]
    var host: String
    var port: Int

    init() {
        if let data = UserDefaults.standard.data(forKey: Self.storageKey),
           let st = try? JSONDecoder().decode(PersistedState.self, from: data) {
            mode = st.mode
            records = st.records
            descriptions = st.descriptions
            history = st.history
            host = st.host
            port = st.port
        } else {
            mode = "storage"
            records = []
            descriptions = [:]
            history = []
            host = ""
            port = 51700
        }
    }

    func persist() {
        let st = PersistedState(mode: mode, records: records, descriptions: descriptions, history: history, host: host, port: port)
        if let data = try? JSONEncoder().encode(st) {
            UserDefaults.standard.set(data, forKey: Self.storageKey)
        }
    }

    func setEndpoint(host: String, port: Int) {
        self.host = host
        self.port = port
        persist()
    }

    func effectiveQuantity(_ rec: MemoryRecord) -> Int {
        let p = GS1Parser.parse(rec.raw)
        if p.isGs1 && !p.fields.isEmpty {
            if let q = Int(p.quantity), q > 0 { return min(999999, q) }
            return 1
        }
        return max(1, min(999999, rec.quantity))
    }

    func recordDescription(_ rec: MemoryRecord) -> String {
        let key = GS1Parser.productKey(rec.raw)
        if let d = descriptions[key] { return d }
        return rec.descriptionText
    }

    func setDescription(recordID: UUID, description: String) {
        guard let idx = records.firstIndex(where: { $0.id == recordID }) else { return }
        let desc = String(description.trimmingCharacters(in: .whitespacesAndNewlines).prefix(200))
        let key = GS1Parser.productKey(records[idx].raw)
        descriptions[key] = desc
        for i in records.indices where GS1Parser.productKey(records[i].raw) == key {
            records[i].descriptionText = desc
        }
        persist()
    }

    func updateRecord(id: UUID, quantity: Int, description: String, lot: String, productionIso: String, expiryIso: String, parsed: Gs1ParsedResult) {
        guard let idx = records.firstIndex(where: { $0.id == id }) else { return }
        var rec = records[idx]
        let q = max(1, quantity)
        if parsed.isGs1 && !parsed.fields.isEmpty {
            rec.raw = GS1Parser.setQuantity(rec.raw, min(999999, q))
            rec.quantity = min(999999, q)
        } else {
            rec.quantity = min(999, q)
        }
        let parsedLot = parsed.lot.trimmingCharacters(in: .whitespacesAndNewlines)
        let parsedProd = parsed.productionDate
        let parsedExp = parsed.expiryDate
        let newLot = String(lot.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40))
        rec.lotCode = newLot == parsedLot ? "" : newLot
        rec.productionDate = productionIso == parsedProd ? "" : productionIso
        rec.expiryDate = expiryIso == parsedExp ? "" : expiryIso
        records[idx] = rec
        let desc = String(description.trimmingCharacters(in: .whitespacesAndNewlines).prefix(200))
        let key = GS1Parser.productKey(rec.raw)
        descriptions[key] = desc
        for i in records.indices where GS1Parser.productKey(records[i].raw) == key {
            records[i].descriptionText = desc
        }
        persist()
    }

    func removeRecord(id: UUID) -> MemoryRecord? {
        guard let idx = records.firstIndex(where: { $0.id == id }) else { return nil }
        let removed = records.remove(at: idx)
        let key = GS1Parser.productKey(removed.raw)
        let stillUsed = records.contains { GS1Parser.productKey($0.raw) == key }
        if !stillUsed { descriptions.removeValue(forKey: key) }
        persist()
        return removed
    }

    func clearMemory() {
        records.removeAll()
        descriptions.removeAll()
        persist()
    }

    func clearHistory() {
        history.removeAll()
        persist()
    }

    func addHistory(_ entry: HistoryEntry) {
        history.insert(entry, at: 0)
        if history.count > Self.historyMax { history = Array(history.prefix(Self.historyMax)) }
        persist()
    }

    func updateHistory(id: UUID, status: String, message: String? = nil) {
        guard let idx = history.firstIndex(where: { $0.id == id }) else { return }
        history[idx].status = status
        if let message = message { history[idx].message = message }
        persist()
    }

    func uploadItems() -> [WireItem] {
        var out: [WireItem] = []
        let total = records.count
        for (i, rec) in records.enumerated() {
            let wire = GS1Parser.formatWire(
                raw: rec.raw,
                description: recordDescription(rec),
                lot: rec.lotCode,
                productionIso: rec.productionDate,
                expiryIso: rec.expiryDate
            )
            out.append(WireItem(raw: rec.raw, format: rec.format, wire: wire, time: rec.time,
                                label: "Record \(i + 1)/\(total)", quantity: effectiveQuantity(rec)))
        }
        return out
    }

    static func transmissionCopies(_ item: WireItem) -> Int {
        if item.quantity <= 1 || GS1Parser.parse(item.raw).isGs1 { return 1 }
        return max(1, min(999, item.quantity))
    }

    func process(rawInput: String, format: String) -> ProcessOutcome {
        var raw = rawInput.replacingOccurrences(of: "\r", with: "").replacingOccurrences(of: "\n", with: "")
        while raw.hasPrefix(String(GS1Parser.gs)) { raw.removeFirst() }
        let strippedDesc = GS1Parser.parseEmbeddedDescription(raw)
        raw = strippedDesc.code
        let embeddedDesc = strippedDesc.description
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let upper = trimmed.uppercased()
        let nowMs = Date().timeIntervalSince1970 * 1000.0

        if upper.hasPrefix("%%SPECCODE") {
            switch upper {
            case "%%SPECCODE11":
                mode = "storage"; persist()
                return ProcessOutcome(kind: .config, label: "Memorizza in memoria", message: "Modalita' Memorizzazione attiva.", status: "CONFIG", modeChanged: true, records: records.count)
            case "%%SPECCODE10":
                mode = "realtime"; persist()
                return ProcessOutcome(kind: .config, label: "Tempo reale", message: "Modalita' Tempo reale attiva.", status: "CONFIG", modeChanged: true, records: records.count)
            case "%%SPECCODE16":
                if records.isEmpty {
                    return ProcessOutcome(kind: .ignored, label: "Carica tutti i codici", message: "Memoria vuota: nessun codice da inviare.", status: "CONFIG", records: 0)
                }
                let items = uploadItems()
                return ProcessOutcome(kind: .upload, label: "Carica tutti i codici", message: "Invio al PC di \(items.count) codici in memoria.", items: items, status: "PENDING", records: records.count)
            case "%%SPECCODE18":
                let n = records.count
                clearMemory()
                return ProcessOutcome(kind: .clear, label: "Cancella memoria", message: "Memoria svuotata (\(n) codici).", status: "CONFIG", cleared: true, records: 0)
            case "%%SPECCODE93":
                return ProcessOutcome(kind: .config, label: "Predefinito di fabbrica", message: "Impostazioni predefinite ripristinate.", status: "CONFIG", modeChanged: true, records: records.count)
            case "%%SPECCODE17":
                return ProcessOutcome(kind: .config, label: "Record totali", message: "Record in memoria: \(records.count).", status: "CONFIG", records: records.count)
            case "%%SPECCODE99":
                return ProcessOutcome(kind: .config, label: "Accoppiamento", message: "Collegamento al ricevitore in corso.", status: "CONFIG", records: records.count)
            default:
                return ProcessOutcome(kind: .ignored, label: "Comando", message: "Comando non gestito in questa versione iOS.", raw: raw, format: format, status: "CONFIG", records: records.count)
            }
        }

        if trimmed.isEmpty {
            return ProcessOutcome(kind: .ignored, label: "Lettura ignorata", message: "Codice vuoto.", raw: raw, format: format, status: "IGNORED", records: records.count)
        }

        let key = GS1Parser.productKey(raw)
        if !embeddedDesc.isEmpty {
            descriptions[key] = embeddedDesc
            for i in records.indices where GS1Parser.productKey(records[i].raw) == key {
                records[i].descriptionText = embeddedDesc
            }
        }
        let desc = descriptions[key] ?? ""

        if mode == "storage" {
            let rec = MemoryRecord(raw: raw, format: format, time: nowMs, quantity: 1, descriptionText: desc, lotCode: "", expiryDate: "", productionDate: "")
            records.append(rec)
            persist()
            let wire = GS1Parser.formatWire(raw: raw, description: desc, lot: "", productionIso: "", expiryIso: "")
            return ProcessOutcome(kind: .stored, label: "Codice memorizzato", message: "Codice salvato in MEMORIA.", raw: raw, format: format, wire: wire, status: "STORED", records: records.count)
        }
        let wire = GS1Parser.formatWire(raw: raw, description: desc, lot: "", productionIso: "", expiryIso: "")
        return ProcessOutcome(kind: .realtime, label: "Codice \(format) → PC", message: "Invio al PC in tempo reale.", raw: raw, format: format, wire: wire, status: "PENDING", records: records.count)
    }
}

// MARK: - Photo store (copia interna + copia locale in Documenti)

enum PhotoStore {
    private static let fm = FileManager.default

    static var documentsURL: URL {
        fm.urls(for: .documentDirectory, in: .userDomainMask).first ?? URL(fileURLWithPath: NSTemporaryDirectory())
    }

    static func internalDir() -> URL {
        let dir = documentsURL.appendingPathComponent("foto_prodotto", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    static func localDir() -> URL {
        let dir = documentsURL.appendingPathComponent("TeraD5100", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    static func internalFile(for raw: String) -> URL {
        internalDir().appendingPathComponent(GS1Parser.photoFileName(for: raw))
    }

    static func localFile(for raw: String) -> URL {
        localDir().appendingPathComponent(GS1Parser.photoFileName(for: raw))
    }

    static func decodeDataUrl(_ dataUrl: String) -> Data? {
        guard let comma = dataUrl.firstIndex(of: ",") else { return nil }
        let b64 = String(dataUrl[dataUrl.index(after: comma)...])
        return Data(base64Encoded: b64, options: .ignoreUnknownCharacters)
    }

    static func saveInternal(raw: String, dataUrl: String) -> Bool {
        guard let data = decodeDataUrl(dataUrl), data.count >= 32 else { return false }
        do {
            try data.write(to: internalFile(for: raw), options: .atomic)
            return true
        } catch { return false }
    }

    static func internalDataUrl(for raw: String) -> String? {
        let url = internalFile(for: raw)
        guard let data = try? Data(contentsOf: url), data.count >= 32 else { return nil }
        return "data:image/jpeg;base64," + data.base64EncodedString()
    }

    static func hasInternalPhoto(for raw: String) -> Bool {
        let url = internalFile(for: raw)
        guard fm.fileExists(atPath: url.path),
              let attrs = try? fm.attributesOfItem(atPath: url.path),
              let size = attrs[.size] as? NSNumber else { return false }
        return size.intValue > 32
    }

    static func saveLocal(raw: String, dataUrl: String) -> String? {
        guard let data = decodeDataUrl(dataUrl), data.count >= 32 else { return nil }
        let url = localFile(for: raw)
        do {
            try data.write(to: url, options: .atomic)
            return "TeraD5100/" + url.lastPathComponent
        } catch { return nil }
    }

    static func deleteInternal(raw: String) {
        try? fm.removeItem(at: internalFile(for: raw))
    }

    static func deleteLocal(raw: String) {
        try? fm.removeItem(at: localFile(for: raw))
    }

    static func deleteAll() {
        for dir in [internalDir(), localDir()] {
            if let files = try? fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) {
                for f in files { try? fm.removeItem(at: f) }
            }
        }
    }
}
