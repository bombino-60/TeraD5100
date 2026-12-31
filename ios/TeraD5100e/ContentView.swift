import SwiftUI
import UIKit

extension Color {
    init(hex: UInt32) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255.0,
            green: Double((hex >> 8) & 0xFF) / 255.0,
            blue: Double(hex & 0xFF) / 255.0,
            opacity: 1.0
        )
    }
    static let tdBG = Color(hex: 0x0A1020)
    static let tdPanel = Color(hex: 0x121B30)
    static let tdPanel2 = Color(hex: 0x1A2540)
    static let tdPanel3 = Color(hex: 0x0B1322)
    static let tdStroke = Color(hex: 0x243252)
    static let tdText = Color(hex: 0xE8EEF9)
    static let tdMuted = Color(hex: 0x93A0B8)
    static let tdDim = Color(hex: 0x64708A)
    static let tdOrange = Color(hex: 0xF26A2E)
    static let tdGreen = Color(hex: 0x34D399)
    static let tdRed = Color(hex: 0xF87171)
    static let tdAmber = Color(hex: 0xF5B841)
}

private let shortDateFormatter: DateFormatter = {
    let f = DateFormatter()
    f.locale = Locale(identifier: "it_IT")
    f.dateFormat = "dd/MM HH:mm:ss"
    return f
}()

private func shortDate(_ ms: Double) -> String {
    shortDateFormatter.string(from: Date(timeIntervalSince1970: ms / 1000.0))
}

struct ScannerOverlay: View {
    let active: Bool
    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let c: CGFloat = 24
            let o: CGFloat = 6
            Path { p in
                let l = o, t = o, r = w - o, b = h - o
                p.move(to: CGPoint(x: l, y: t + c)); p.addLine(to: CGPoint(x: l, y: t)); p.addLine(to: CGPoint(x: l + c, y: t))
                p.move(to: CGPoint(x: r - c, y: t)); p.addLine(to: CGPoint(x: r, y: t)); p.addLine(to: CGPoint(x: r, y: t + c))
                p.move(to: CGPoint(x: r, y: b - c)); p.addLine(to: CGPoint(x: r, y: b)); p.addLine(to: CGPoint(x: r - c, y: b))
                p.move(to: CGPoint(x: l + c, y: b)); p.addLine(to: CGPoint(x: l, y: b)); p.addLine(to: CGPoint(x: l, y: b - c))
            }
            .stroke(active ? Color.tdAmber : Color.tdOrange, style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
        }
        .allowsHitTesting(false)
    }
}

struct ContentView: View {
    @EnvironmentObject var model: AppModel
    @State private var detailRecord: MemoryRecord?
    @State private var showMenu = false
    @State private var showSimulate = false
    @State private var showConnection = false
    @State private var historyExpanded = false

    var body: some View {
        ZStack {
            Color.tdBG.ignoresSafeArea()
            ScrollView {
                VStack(spacing: 10) {
                    header
                    previewCard
                    controls
                    hintText
                    connectionArea
                    modeChip
                    memoryCard
                    historyCard
                }
                .padding(.horizontal, 14)
                .padding(.top, 10)
                .padding(.bottom, 30)
            }
        }
        .alert(item: Binding<AppAlert?>(
            get: { model.alert },
            set: { model.alert = $0 }
        )) { a in
            if let sec = a.secondaryTitle {
                return Alert(
                    title: Text(a.title),
                    message: Text(a.message),
                    primaryButton: .default(Text(a.primaryTitle)) { a.primaryAction?() },
                    secondaryButton: .cancel(Text(sec)) { a.secondaryAction?() }
                )
            }
            return Alert(title: Text(a.title), message: Text(a.message), dismissButton: .default(Text(a.primaryTitle)) { a.primaryAction?() })
        }
        .sheet(item: $detailRecord) { rec in
            DetailView(recordID: rec.id).environmentObject(model)
        }
        .sheet(isPresented: $showSimulate) {
            SimulateSheet().environmentObject(model)
        }
        .sheet(isPresented: $showConnection) {
            ConnectionSheet().environmentObject(model)
        }
        .confirmationDialog("Menu", isPresented: $showMenu, titleVisibility: .visible) {
            Button("Simula lettura") { showSimulate = true }
            Button("Collegamento ricevitore") { showConnection = true }
            Button("Annulla", role: .cancel) {}
        }
    }

    private var header: some View {
        HStack(spacing: 8) {
            Button(action: { showMenu = true }) {
                Text("☰")
                    .font(.system(size: 26, weight: .bold))
                    .foregroundColor(.tdText)
                    .padding(.horizontal, 4)
                    .padding(.vertical, 2)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("menuButton")

            VStack(alignment: .leading, spacing: 1) {
                HStack(spacing: 0) {
                    Text("Tera").foregroundColor(.tdOrange)
                    Text("D5100e").foregroundColor(.tdText)
                }
                .font(.system(size: 25, weight: .bold))
                .accessibilityIdentifier("appTitle")
                Text("Emulatore Tera D5100 · 2D Barcode Reader")
                    .font(.system(size: 11))
                    .foregroundColor(.tdMuted)
            }
            Spacer()
            Button(action: { showConnection = true }) {
                Circle()
                    .fill(model.linkConnected ? Color.tdGreen : Color.tdMuted)
                    .frame(width: 18, height: 18)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("connectionDot")
            Text("99%")
                .font(.system(size: 13, weight: .bold))
                .foregroundColor(.tdText)
                .padding(.horizontal, 8)
                .padding(.vertical, 5)
                .background(Color.tdPanel2)
                .cornerRadius(9)
        }
    }

    private var previewCard: some View {
        ZStack {
            CameraPreviewView(session: model.camera.session)
                .frame(maxWidth: .infinity)
                .frame(height: 260)
                .background(Color.black)
            ScannerOverlay(active: model.scanActive)
            if model.camera.errorText.isEmpty && !model.camera.authorized {
                Text("Anteprima fotocamera")
                    .font(.footnote)
                    .foregroundColor(.tdMuted)
                    .padding(10)
                    .background(Color.tdPanel3.opacity(0.9))
                    .cornerRadius(9)
            } else if !model.camera.errorText.isEmpty {
                Text(model.camera.errorText)
                    .font(.footnote)
                    .foregroundColor(.tdMuted)
                    .multilineTextAlignment(.center)
                    .padding(10)
                    .background(Color.tdPanel3.opacity(0.9))
                    .cornerRadius(9)
            }
            VStack {
                HStack {
                    Spacer()
                    Button(action: { model.camera.toggleTorch() }) {
                        Text(model.camera.torchOn ? "Luce ON" : "Luce OFF")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(model.camera.torchOn ? Color.black : (model.camera.torchAvailable ? Color.tdAmber : Color.tdDim))
                            .padding(.horizontal, 11)
                            .padding(.vertical, 6)
                            .background(model.camera.torchOn ? Color.tdAmber : Color.tdPanel3.opacity(0.92))
                            .cornerRadius(16)
                            .overlay(
                                RoundedRectangle(cornerRadius: 16)
                                    .stroke(model.camera.torchOn ? Color.clear : Color.tdAmber.opacity(model.camera.torchAvailable ? 0.55 : 0.22), lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("torchButton")
                }
                .padding(8)
                Spacer()
            }
            if model.scanActive {
                VStack {
                    Text("● SCANSIONE ATTIVA — inquadra il codice")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(.black)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 5)
                        .background(Color.tdAmber)
                        .cornerRadius(20)
                        .padding(.top, 8)
                    Spacer()
                }
            }
        }
        .frame(height: 260)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .padding(10)
        .background(Color.tdPanel)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.tdStroke, lineWidth: 1))
    }

    private var controls: some View {
        HStack(spacing: 8) {
            Button(action: { model.sendAllToPc() }) {
                Text("Invia\nal PC")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(.tdGreen)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .frame(height: 58)
                    .background(Color.tdPanel2)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.tdGreen.opacity(0.5), lineWidth: 1))
                    .cornerRadius(12)
            }
            .buttonStyle(.plain)
            .disabled(model.batchBusy)
            .accessibilityIdentifier("sendAllButton")

            Button(action: { model.toggleScan() }) {
                ZStack {
                    Circle().fill(Color.tdOrange).frame(width: 88, height: 88)
                    VStack(spacing: 1) {
                        Text("GRILLETTO").font(.system(size: 8.5, weight: .bold)).foregroundColor(.white)
                        Image(systemName: "camera.viewfinder").font(.system(size: 26, weight: .bold)).foregroundColor(.white)
                    }
                }
                .frame(width: 88, height: 88)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("triggerButton")

            Button(action: { model.clearMemory() }) {
                Text("Cancella\nmemoria")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(.tdRed)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .frame(height: 58)
                    .background(Color.tdPanel2)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.tdRed.opacity(0.5), lineWidth: 1))
                    .cornerRadius(12)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("clearMemoryButton")
        }
        .frame(height: 96)
    }

    private var hintText: some View {
        Text(model.scanActive
             ? "Lettura in corso: inquadra il codice; tocca GRILLETTO per annullare."
             : (model.mode == "storage"
                ? "Inquadra il codice nel mirino, poi tocca GRILLETTO: salvato in MEMORIA."
                : "Inquadra il codice nel mirino, poi tocca GRILLETTO: inviato subito al PC."))
            .font(.system(size: 12))
            .foregroundColor(.tdMuted)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
    }

    private var connectionArea: some View {
        VStack(spacing: 3) {
            Button(action: { showConnection = true }) {
                HStack(spacing: 6) {
                    Circle().fill(model.linkConnected ? Color.tdGreen : Color.tdMuted).frame(width: 7, height: 7)
                    Text(model.connectionInfo).font(.system(size: 11.5, weight: .semibold)).foregroundColor(model.linkConnected ? .tdGreen : .tdMuted)
                    if !model.host.isEmpty {
                        Text("· \(model.host):\(String(model.port))").font(.system(size: 11)).foregroundColor(.tdDim)
                    }
                }
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("connectionStatus")
            if !model.statusMessage.isEmpty {
                Text(model.statusMessage)
                    .font(.system(size: 11))
                    .foregroundColor(.tdMuted)
                    .multilineTextAlignment(.center)
            }
        }
    }

    private var modeChip: some View {
        Button(action: { model.toggleMode() }) {
            Text("Modalità: \(model.mode == "storage" ? "Memorizzazione" : "Tempo reale") ⇄")
                .font(.system(size: 12.5, weight: .bold))
                .foregroundColor(.black)
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .background(model.mode == "storage" ? Color.tdAmber : Color.tdGreen)
                .cornerRadius(20)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("modeChip")
    }

    private var memoryCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("MEMORIA").font(.system(size: 12, weight: .bold)).foregroundColor(.tdText).kerning(0.5)
                Spacer()
                Text("\(model.records.count) / 4096").font(.system(size: 11.5, weight: .semibold)).foregroundColor(.tdMuted)
            }
            .padding(.horizontal, 4)
            if model.records.isEmpty {
                Text("Nessun codice in memoria.")
                    .font(.system(size: 12.5))
                    .foregroundColor(.tdMuted)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(8)
            } else {
                ForEach(Array(model.records.reversed())) { rec in
                    HStack(spacing: 8) {
                        Text("\(model.engine.effectiveQuantity(rec))")
                            .font(.system(size: 13.5, weight: .bold, design: .monospaced))
                            .foregroundColor(.tdOrange)
                            .frame(width: 34)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(rec.raw)
                                .font(.system(size: 13, weight: .bold, design: .monospaced))
                                .foregroundColor(.tdText)
                                .lineLimit(1)
                                .truncationMode(.middle)
                            let desc = model.engine.recordDescription(rec)
                            if !desc.isEmpty {
                                Text(desc)
                                    .font(.system(size: 12))
                                    .foregroundColor(.tdText)
                                    .lineLimit(1)
                            }
                            Text("\(shortDate(rec.time)) · \(rec.format)")
                                .font(.system(size: 10.5))
                                .foregroundColor(.tdMuted)
                        }
                        Spacer(minLength: 4)
                        Button(action: { model.removeRecord(rec) }) {
                            Text("✕").font(.system(size: 16, weight: .bold)).foregroundColor(.tdRed).padding(6)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(Color.tdPanel3)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.tdStroke.opacity(0.6), lineWidth: 1))
                    .cornerRadius(10)
                    .contentShape(Rectangle())
                    .onTapGesture { detailRecord = rec }
                }
            }
        }
        .padding(10)
        .background(Color.tdPanel)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.tdStroke, lineWidth: 1))
    }

    private var historyCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button(action: { historyExpanded.toggle() }) {
                HStack {
                    Text("CRONOLOGIA LETTURE").font(.system(size: 12, weight: .bold)).foregroundColor(.tdMuted).kerning(0.5)
                    Spacer()
                    Text("(\(model.history.count))").font(.system(size: 11.5, weight: .semibold)).foregroundColor(.tdMuted)
                    Text(historyExpanded ? "▾" : "▸").font(.system(size: 12, weight: .bold)).foregroundColor(.tdMuted)
                }
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("historyHeader")
            if historyExpanded {
                if model.history.isEmpty {
                    Text("Nessuna lettura registrata.").font(.system(size: 12)).foregroundColor(.tdMuted)
                } else {
                    ForEach(model.history.prefix(10)) { h in
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(shortDate(h.time)) · \(h.status)").font(.system(size: 11, weight: .semibold)).foregroundColor(.tdMuted)
                            Text(h.label).font(.system(size: 12.5, weight: .semibold)).foregroundColor(.tdText)
                            if !h.raw.isEmpty {
                                Text(h.raw).font(.system(size: 11.5, design: .monospaced)).foregroundColor(.tdText)
                            }
                            if !h.wireText.isEmpty {
                                Text(h.wireText).font(.system(size: 11, design: .monospaced)).foregroundColor(.tdAmber)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.vertical, 4)
                    }
                    Button("Pulisci cronologia") { model.clearHistory() }
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.tdRed)
                }
            }
        }
        .padding(10)
        .background(Color.tdPanel)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.tdStroke, lineWidth: 1))
    }
}

// MARK: - Dettaglio codice / MEMORIA

struct DetailView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let recordID: UUID

    @State private var raw = ""
    @State private var parsed = Gs1ParsedResult()
    @State private var qtyText = "1"
    @State private var descText = ""
    @State private var lotText = ""
    @State private var prodText = ""
    @State private var expText = ""
    @State private var errorText = ""
    @State private var statusText = ""
    @State private var statusIsError = false
    @State private var hasPhoto = false
    @State private var photoImage: UIImage?
    @State private var showCapture = false
    @State private var overwritePrompt = false
    @State private var pendingOverwriteDataUrl: String?
    @State private var loaded = false

    private var displayNo: Int {
        if let idx = model.records.firstIndex(where: { $0.id == recordID }) {
            return model.records.count - idx
        }
        return 1
    }

    var body: some View {
        ZStack {
            Color.tdBG.ignoresSafeArea()
            VStack(spacing: 0) {
                Text(String(format: "Dettaglio codice · MEMORIA %02d", displayNo))
                    .font(.system(size: 21, weight: .bold))
                    .foregroundColor(.tdText)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.top, 18)
                    .padding(.bottom, 10)
                ScrollView {
                    VStack(alignment: .leading, spacing: 8) {
                        sectionTitle("CODICE DECODIFICATO")
                        Text(raw.isEmpty ? "-" : raw)
                            .font(.system(size: 15, weight: .bold, design: .monospaced))
                            .foregroundColor(.tdText)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(10)
                            .background(Color.tdPanel3)
                            .overlay(RoundedRectangle(cornerRadius: 9).stroke(Color.tdStroke, lineWidth: 1))
                            .cornerRadius(9)

                        sectionTitle("LOTTO E DATE")
                        if !parsed.gtin.isEmpty {
                            infoRow("Codice", parsed.gtin)
                        }
                        fieldRow("Lotto", text: $lotText, keyboard: .asciiCapable, identifier: "lotField")
                        fieldRow("Data di produzione", text: $prodText, keyboard: .numbersAndPunctuation, identifier: "productionField")
                        fieldRow("Data di scadenza", text: $expText, keyboard: .numbersAndPunctuation, identifier: "expiryField")
                        Text("Facoltativi · inviati a Magazzino (lotto esistente: dati in archivio).")
                            .font(.system(size: 11))
                            .foregroundColor(.tdDim)

                        sectionTitle("QUANTITÀ")
                        fieldRow("Quantità", text: $qtyText, keyboard: .numberPad, identifier: "quantityField")
                        Text(parsed.isGs1 && !parsed.fields.isEmpty ? "AI 37 · default 1" : "1-999 · inviato al PC ripetuto")
                            .font(.system(size: 11))
                            .foregroundColor(.tdDim)

                        sectionTitle("DESCRIZIONE ARTICOLO")
                        TextField("Descrizione articolo", text: $descText)
                            .styledField()
                            .accessibilityIdentifier("descriptionField")
                        Text("Max 200 caratteri.")
                            .font(.system(size: 11))
                            .foregroundColor(.tdDim)

                        sectionTitle("FOTO PRODOTTO")
                        if hasPhoto, let img = photoImage {
                            ZStack(alignment: .topTrailing) {
                                Image(uiImage: img)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 190)
                                    .clipShape(RoundedRectangle(cornerRadius: 10))
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.tdStroke, lineWidth: 1))
                                Button(action: removePhoto) {
                                    Text("✕")
                                        .font(.system(size: 16, weight: .bold))
                                        .foregroundColor(.white)
                                        .frame(width: 36, height: 36)
                                        .background(Color(hex: 0xCCB91C1C))
                                        .clipShape(Circle())
                                }
                                .buttonStyle(.plain)
                                .padding(8)
                                .accessibilityIdentifier("removePhotoButton")
                            }
                        } else {
                            Button(action: { showCapture = true }) {
                                Text("Scatta foto")
                                    .font(.system(size: 15, weight: .bold))
                                    .foregroundColor(.white)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(Color.tdOrange)
                                    .cornerRadius(11)
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("takePhotoButton")
                        }
                        Text(statusText.isEmpty ? "Inviata a Magazzino; offline in TeraD5100. X per rimuovere." : statusText)
                            .font(.system(size: 11))
                            .foregroundColor(statusIsError ? .tdRed : (statusText.isEmpty ? .tdDim : .tdGreen))
                        if !errorText.isEmpty {
                            Text(errorText).font(.system(size: 12, weight: .semibold)).foregroundColor(.tdRed)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 16)
                }
                HStack {
                    Spacer()
                    Button("CHIUDI") { dismiss() }
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(.tdMuted)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                    Button("SALVA") { save() }
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(.tdOrange)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .accessibilityIdentifier("saveButton")
                }
                .padding(.horizontal, 10)
                .padding(.bottom, 8)
            }
        }
        .onAppear { load() }
        .fullScreenCover(isPresented: $showCapture) {
            PhotoCaptureView(codeLabel: parsed.gtin.isEmpty ? raw : parsed.gtin) { dataUrl in
                handleCapturedPhoto(dataUrl)
            }
        }
        .alert("Foto già presente", isPresented: $overwritePrompt) {
            Button("Sovrascrivi") {
                if let data = pendingOverwriteDataUrl {
                    pendingOverwriteDataUrl = nil
                    uploadPhoto(dataUrl: data, overwrite: true)
                }
            }
            Button("Annulla", role: .cancel) {
                pendingOverwriteDataUrl = nil
                statusText = "Foto non inviata: la foto esistente non è stata modificata."
                statusIsError = true
            }
        } message: {
            Text("L'articolo ha già una foto in magazzino. Vuoi sovrascriverla con questa nuova foto?")
        }
    }

    private func sectionTitle(_ s: String) -> some View {
        Text(s)
            .font(.system(size: 12, weight: .bold))
            .foregroundColor(.tdOrange)
            .kerning(0.4)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 8)
    }

    private func infoRow(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label).font(.system(size: 13)).foregroundColor(.tdMuted)
            Spacer()
            Text(value).font(.system(size: 14, weight: .semibold)).foregroundColor(.tdText)
        }
        .padding(.vertical, 3)
    }

    private func fieldRow(_ label: String, text: Binding<String>, keyboard: UIKeyboardType, identifier: String) -> some View {
        HStack(spacing: 8) {
            Text(label).font(.system(size: 13)).foregroundColor(.tdMuted)
            Spacer()
            TextField(label, text: text)
                .keyboardType(keyboard)
                .multilineTextAlignment(.trailing)
                .styledField(width: 150)
                .accessibilityIdentifier(identifier)
        }
    }

    private func load() {
        guard !loaded else { return }
        loaded = true
        guard let rec = model.records.first(where: { $0.id == recordID }) else { return }
        raw = rec.raw
        parsed = GS1Parser.parse(rec.raw)
        qtyText = String(model.engine.effectiveQuantity(rec))
        descText = model.engine.recordDescription(rec)
        lotText = rec.lotCode.isEmpty ? parsed.lot : rec.lotCode
        let parsedProd = parsed.productionDate
        let prodIso = rec.productionDate.isEmpty ? parsedProd : rec.productionDate
        prodText = DateUtil.isoToDisplay(prodIso)
        let parsedExp = parsed.expiryDate
        let expIso = rec.expiryDate.isEmpty ? parsedExp : rec.expiryDate
        expText = DateUtil.isoToDisplay(expIso)
        refreshPhoto()
    }

    private func refreshPhoto() {
        if PhotoStore.hasInternalPhoto(for: raw) {
            hasPhoto = true
            photoImage = UIImage(contentsOfFile: PhotoStore.internalFile(for: raw).path)
        } else {
            hasPhoto = false
            photoImage = nil
        }
    }

    private func removePhoto() {
        model.removeInternalPhoto(raw: raw)
        refreshPhoto()
        statusText = "Foto rimossa: puoi scattarne una nuova."
        statusIsError = false
    }

    private func save() {
        guard let expIso = DateUtil.displayToIso(expText) else {
            errorText = "Data di scadenza non valida (GG/MM/AAAA)."
            return
        }
        guard let prodIso = DateUtil.displayToIso(prodText) else {
            errorText = "Data di produzione non valida (GG/MM/AAAA)."
            return
        }
        errorText = ""
        let q = max(1, Int(qtyText.trimmingCharacters(in: .whitespacesAndNewlines)) ?? 1)
        model.saveRecordEdits(recordID: recordID, quantity: q, description: descText, lot: lotText, productionIso: prodIso, expiryIso: expIso, parsed: parsed)
        dismiss()
    }

    private func handleCapturedPhoto(_ dataUrl: String) {
        if !PhotoStore.saveInternal(raw: raw, dataUrl: dataUrl) {
            statusText = "Salvataggio foto non riuscito."
            statusIsError = true
            return
        }
        refreshPhoto()
        if model.mode == "storage" {
            statusText = "Memorizzazione: salvataggio foto in locale..."
            statusIsError = false
            model.savePhotoLocally(rawCode: raw, dataUrl: dataUrl) { path in
                if let path = path {
                    statusText = "Memorizzazione: foto salvata in locale: \(path)."
                    statusIsError = false
                } else {
                    statusText = "Salvataggio locale non riuscito."
                    statusIsError = true
                }
            }
        } else {
            uploadPhoto(dataUrl: dataUrl, overwrite: false)
        }
    }

    private func uploadPhoto(dataUrl: String, overwrite: Bool) {
        statusText = overwrite ? "Sovrascrittura foto in corso..." : "Invio foto a CRI Magazzino..."
        statusIsError = false
        model.uploadSinglePhoto(rawCode: raw, description: descText.trimmingCharacters(in: .whitespacesAndNewlines), dataUrl: dataUrl, overwrite: overwrite) { res in
            switch res.status {
            case .ok:
                var msg = res.overwritten ? "Foto sostituita nel magazzino" : "Foto inviata al magazzino"
                if !res.itemCode.isEmpty {
                    msg += " per \(res.itemCode)" + (res.itemDescription.isEmpty ? "" : " - \(res.itemDescription)")
                }
                if !res.fileName.isEmpty { msg += " (\(res.fileName))" }
                statusText = msg + "."
                statusIsError = false
            case .photoExists:
                pendingOverwriteDataUrl = dataUrl
                overwritePrompt = true
            case .unavailable:
                statusText = "Magazzino non disponibile: salvataggio foto in locale..."
                model.savePhotoLocally(rawCode: raw, dataUrl: dataUrl) { path in
                    if let path = path {
                        statusText = "Offline: foto salvata in locale: \(path)."
                        statusIsError = false
                    } else {
                        statusText = "Salvataggio locale non riuscito."
                        statusIsError = true
                    }
                }
            case .itemNotFound, .error:
                statusText = "Foto non inviata: \(res.message)"
                statusIsError = true
            }
        }
    }
}

private extension View {
    func styledField(width: CGFloat? = nil) -> some View {
        self
            .textFieldStyle(.plain)
            .foregroundColor(.tdText)
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .frame(width: width)
            .background(Color.tdPanel3)
            .overlay(RoundedRectangle(cornerRadius: 9).stroke(Color.tdStroke, lineWidth: 1))
            .cornerRadius(9)
    }
}

// MARK: - Foto prodotto

struct PhotoCaptureView: View {
    @Environment(\.dismiss) private var dismiss
    let codeLabel: String
    let onCaptured: (String) -> Void
    @StateObject private var controller = PhotoCaptureController()
    @State private var status = "Apertura fotocamera..."
    @State private var capturing = false

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            CameraPreviewView(session: controller.session).ignoresSafeArea()
            VStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Foto prodotto").font(.system(size: 19, weight: .bold)).foregroundColor(.white)
                    Text(codeLabel.isEmpty ? "Inquadra il prodotto e tocca Scatta" : "Codice \(codeLabel) — inquadra e tocca Scatta")
                        .font(.system(size: 12))
                        .foregroundColor(.tdMuted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.top, 14)
                Spacer()
                VStack(spacing: 10) {
                    Text(controller.errorText.isEmpty ? status : controller.errorText)
                        .font(.system(size: 12))
                        .foregroundColor(.tdMuted)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    HStack(spacing: 8) {
                        if controller.torchAvailable {
                            Button(action: { controller.toggleTorch() }) {
                                Text(controller.torchOn ? "Torcia ON" : "Torcia")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(controller.torchOn ? .black : .tdText)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(controller.torchOn ? Color.tdAmber : Color.tdPanel2)
                                    .cornerRadius(11)
                            }
                            .buttonStyle(.plain)
                        }
                        Button(action: { controller.stop(); dismiss() }) {
                            Text("Annulla")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.tdText)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(Color.tdPanel2)
                                .cornerRadius(11)
                        }
                        .buttonStyle(.plain)
                        Button(action: capture) {
                            Text(capturing ? "Scatto..." : "Scatta")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(Color.tdOrange.opacity(capturing ? 0.5 : 1))
                                .cornerRadius(11)
                        }
                        .buttonStyle(.plain)
                        .disabled(capturing)
                        .accessibilityIdentifier("shutterButton")
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .background(Color.tdPanel.opacity(0.95))
            }
        }
        .onAppear {
            controller.start()
            status = "Inquadra il prodotto e tocca Scatta."
        }
        .onDisappear { controller.stop() }
    }

    private func capture() {
        capturing = true
        status = "Scatto in corso..."
        controller.capture { data in
            capturing = false
            guard let data = data else {
                status = "Scatto non riuscito."
                return
            }
            let dataUrl = "data:image/jpeg;base64," + data.base64EncodedString()
            controller.stop()
            onCaptured(dataUrl)
            dismiss()
        }
    }
}

// MARK: - Simula lettura / Collegamento

struct SimulateSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var text = "%%SpecCode11"

    var body: some View {
        ZStack {
            Color.tdBG.ignoresSafeArea()
            VStack(alignment: .leading, spacing: 16) {
                Text("Simula lettura di un codice").font(.system(size: 19, weight: .bold)).foregroundColor(.tdText)
                TextField("Codice", text: $text)
                    .styledField()
                    .autocapitalization(.none)
                    .disableAutocorrection(true)
                    .accessibilityIdentifier("simulateField")
                HStack {
                    Button("ANNULLA") { dismiss() }
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.tdMuted)
                    Spacer()
                    Button("LEGGI") {
                        let value = text
                        dismiss()
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) {
                            model.simulateRead(value)
                        }
                    }
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(.tdOrange)
                    .accessibilityIdentifier("simulateReadButton")
                }
                Spacer()
            }
            .padding(20)
        }
        .preferredColorScheme(.dark)
    }
}

struct ConnectionSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var host = ""
    @State private var port = "51700"
    @State private var info = ""

    var body: some View {
        ZStack {
            Color.tdBG.ignoresSafeArea()
            VStack(alignment: .leading, spacing: 14) {
                Text("Ricevitore TeraD5100e").font(.system(size: 19, weight: .bold)).foregroundColor(.tdText)
                Text("Collega il PC sulla stessa rete Wi-Fi (ricevitore TCP 51700).")
                    .font(.system(size: 12))
                    .foregroundColor(.tdMuted)
                HStack(spacing: 8) {
                    TextField("IP del PC", text: $host)
                        .styledField()
                        .keyboardType(.numbersAndPunctuation)
                        .autocapitalization(.none)
                        .disableAutocorrection(true)
                    TextField("Porta", text: $port)
                        .styledField(width: 84)
                        .keyboardType(.numberPad)
                }
                HStack(spacing: 8) {
                    Button("CERCA IN RETE") {
                        info = "Ricerca in corso..."
                        model.discoverAndConnect(silent: false)
                        DispatchQueue.main.asyncAfter(deadline: .now() + 2.2) {
                            host = model.host
                            info = model.linkConnected ? "Ricevitore collegato." : "Nessun ricevitore trovato."
                        }
                    }
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(.tdText)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 11)
                    .background(Color.tdPanel2)
                    .cornerRadius(10)
                    .buttonStyle(.plain)
                    Button("COLLEGA") {
                        if let p = Int(port.trimmingCharacters(in: .whitespacesAndNewlines)) {
                            model.connect(to: host, port: p)
                            dismiss()
                        } else {
                            info = "Porta non valida."
                        }
                    }
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 11)
                    .background(Color.tdOrange)
                    .cornerRadius(10)
                    .buttonStyle(.plain)
                }
                Button("DISCONNETTI") {
                    model.disconnectLink()
                    info = "Disconnesso."
                }
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.tdRed)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 11)
                .background(Color.tdPanel2)
                .cornerRadius(10)
                .buttonStyle(.plain)
                Text(info.isEmpty ? model.connectionInfo : info)
                    .font(.system(size: 12))
                    .foregroundColor(model.linkConnected ? .tdGreen : .tdMuted)
                Spacer()
                Button("CHIUDI") { dismiss() }
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(.tdMuted)
                    .frame(maxWidth: .infinity, alignment: .trailing)
            }
            .padding(20)
        }
        .preferredColorScheme(.dark)
        .onAppear {
            host = model.host
            port = String(model.port)
        }
    }
}
