package it.terad5100.core;

import java.io.UnsupportedEncodingException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Motore dell'emulatore Tera D5100 (manuale TR-UM017-IT-ZQ Ver.02.1.04).
 *
 * Elabora ogni codice letto (dalla fotocamera o dall'inserimento manuale di test):
 *  - i codici di configurazione del manuale cambiano le impostazioni emulate (CommandCatalog);
 *  - in modalita' "tempo reale" i codici dati vengono formattati e trasmessi al PC (ricevitore USB virtuale);
 *  - in modalita' "memorizzazione" vengono salvati nella memoria flash e caricati con "Carica tutti i codici" (%%SpecCode16).
 *
 * Classe pura Java (nessuna dipendenza da Android) per poter essere testata su JVM desktop.
 */
public final class TeraEngine {
    public static final String FW_VERSION = "Ver.02.1.04";
    public static final String FW_RESPONSE = "Tera D5100 Ver.02.1.04";
    public static final int MEMORY_CAPACITY = 4096;
    public static final int MAX_PREFIX_LEN = 32;
    public static final int MAX_HIDE = 16;
    public static final long PROGRAMMING_TIMEOUT_MS = 20000L;

    public static final String ST_PENDING = "PENDING";
    public static final String ST_DELIVERED = "DELIVERED";
    public static final String ST_FAILED = "FAILED";
    public static final String ST_CONFIG = "CONFIG";
    public static final String ST_CONFIG_ERROR = "CONFIG_ERROR";
    public static final String ST_STORED = "STORED";
    public static final String ST_MEMORY_FULL = "MEMORY_FULL";
    public static final String ST_IGNORED = "IGNORED";

    public static final class Record {
        public String raw;
        public String format;
        public long time;
        /** Quantità articoli per codici senza AI 37 (default 1); per i GS1 vale l'AI 37 nel codice. */
        public int quantity = 1;
        /** Descrizione articolo inserita nel dettaglio codice (testo libero, max 200 caratteri). */
        public String description = "";
        /** Lotto manuale (facoltativo, max 40 caratteri; sovrascrive/aggiunge quello del codice). */
        public String lotCode = "";
        /** Scadenza manuale in formato AAAA-MM-GG (facoltativa; sovrascrive/aggiunge quella del codice). */
        public String expiryDate = "";
        /** Data di produzione manuale in formato AAAA-MM-GG (facoltativa). */
        public String productionDate = "";
    }

    public static final class Input {
        public final String text;
        public final String format;
        public final long time;

        public Input(String text, String format, long time) {
            this.text = text;
            this.format = format;
            this.time = time;
        }
    }

    public static final class WireItem {
        public String raw;
        public String format;
        public String wire;
        public long time;
        public String label;
        /** Quantità articoli associata al record (1 se non impostata). */
        public int quantity = 1;
    }

    /** true se il codice è GS1/UDI con campi riconosciuti (AI 37 gestito nel codice stesso). */
    public static boolean isGs1Code(String raw) {
        Gs1Parser.Result p = Gs1Parser.parse(raw == null ? "" : raw);
        return p.gs1 && p.fields != null && !p.fields.isEmpty();
    }

    /**
     * Copie da trasmettere al PC per un elemento del batch: i codici non GS1 con quantità > 1
     * vengono ripetuti (fino a 999) così il magazzino somma le righe; per i GS1 la quantità è già
     * nell'AI 37 del codice e resta una sola riga.
     */
    public static int transmissionCopies(WireItem w) {
        if (w == null || w.quantity <= 1 || isGs1Code(w.raw)) return 1;
        return Math.max(1, Math.min(999, w.quantity));
    }

    private static int clampQty(int q) {
        if (q < 1) return 1;
        if (q > 999999) return 999999;
        return q;
    }

    /**
     * Quantità effettiva di un record in memoria:
     * - codice GS1 con AI 37: valore dell'AI 37 (default 1 se assente);
     * - codice non GS1: quantità impostata nel dettaglio (1..999999, default 1).
     */
    /** Risultato dell'estrazione del testo fra doppi asterischi (descrizione articolo) dal codice. */
    public static final class DescriptionParse {
        public final String code;
        public final String description;

        DescriptionParse(String code, String description) {
            this.code = code;
            this.description = description;
        }
    }

    /**
     * Estrae dal codice il testo fra doppi asterischi (es. 80725497**cammello a colori**):
     * restituisce il codice senza il marcatore e la descrizione (max 200 caratteri, ultima trovata).
     * Senza coppia **...** chiusa il codice resta invariato e la descrizione e' vuota.
     */
    public static DescriptionParse parseEmbeddedDescription(String input) {
        String src = input == null ? "" : input;
        StringBuilder code = new StringBuilder();
        String desc = "";
        int i = 0;
        while (i < src.length()) {
            int start = src.indexOf("**", i);
            if (start < 0) {
                code.append(src.substring(i));
                break;
            }
            int end = src.indexOf("**", start + 2);
            if (end < 0) {
                code.append(src.substring(i));
                break;
            }
            code.append(src, i, start);
            String inner = src.substring(start + 2, end).trim();
            if (!inner.isEmpty()) {
                desc = inner.length() > 200 ? inner.substring(0, 200) : inner;
            }
            i = end + 2;
        }
        return new DescriptionParse(code.toString(), desc);
    }

    /** Chiave prodotto per la descrizione: GTIN per i codici GS1, altrimenti il codice letto. */
    public static String productKey(String raw) {
        String clean = parseEmbeddedDescription(raw == null ? "" : raw).code;
        Gs1Parser.Result p = Gs1Parser.parse(clean);
        if (p.gs1 && p.gtin != null && !p.gtin.trim().isEmpty()) return "GTIN:" + p.gtin.trim();
        return clean.trim();
    }

    /** Descrizione dell'articolo per un record: quella del prodotto (condivisa), altrimenti il campo del record. */
    public String recordDescription(Record r) {
        if (r == null) return "";
        String key = productKey(r.raw);
        if (productDescriptions.containsKey(key)) {
            String d = productDescriptions.get(key);
            return d == null ? "" : d;
        }
        return r.description == null ? "" : r.description;
    }

    /** Imposta la descrizione per il prodotto del record (aggiorna tutti i record dello stesso prodotto). */
    public void setDescription(Record r, String descInput) {
        if (r == null) return;
        String desc = descInput == null ? "" : descInput.trim();
        if (desc.length() > 200) desc = desc.substring(0, 200);
        String key = productKey(r.raw);
        productDescriptions.put(key, desc);
        for (Record rec : memory) {
            if (key.equals(productKey(rec.raw))) rec.description = desc;
        }
    }

    /** Descrizione del prodotto ricavata dal codice letto (vuota se non impostata). */
    public String descriptionForRaw(String raw) {
        String key = productKey(raw);
        if (productDescriptions.containsKey(key)) {
            String d = productDescriptions.get(key);
            return d == null ? "" : d;
        }
        return "";
    }

    /**
     * Formatta il codice per la trasmissione al PC e, se il prodotto ha una descrizione,
     * la accoda fra doppi asterischi prima del terminatore (es. 80725497**cammello a colori**\r\n):
     * cosi' il programma ricevente (CRI Magazzino) capisce a quale articolo si riferisce.
     */
    public String formatWireWithDescription(String raw, String fmt, long timeMs, String description) {
        return formatWireWithMetadata(raw, fmt, timeMs, description, "", "", "");
    }

    private static boolean isIsoDate(String s) {
        if (s == null || !s.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        try {
            java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            fmt.setLenient(false);
            fmt.parse(s);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Blocco metadati manuali accodato al codice (prima di **descrizione** e del terminatore):
     * {L:<lotto>|S:<AAMMGG>} con L e S facoltativi. CRI Magazzino lo interpreta e lo rimuove
     * dal codice; per un lotto gia' presente usa i dati del lotto in archivio.
     */
    private static String buildLotMetadataMarker(String lotInput, String expiryIsoInput, String productionIsoInput) {
        String lot = lotInput == null ? "" : lotInput.trim();
        if (lot.length() > 40) lot = lot.substring(0, 40);
        lot = lot.replace("|", "/").replace("{", "").replace("}", "");
        String exp = expiryIsoInput == null ? "" : expiryIsoInput.trim();
        String prod = productionIsoInput == null ? "" : productionIsoInput.trim();
        String expYmd = isIsoDate(exp) ? exp.substring(2, 4) + exp.substring(5, 7) + exp.substring(8, 10) : "";
        String prodYmd = isIsoDate(prod) ? prod.substring(2, 4) + prod.substring(5, 7) + prod.substring(8, 10) : "";
        if (lot.isEmpty() && expYmd.isEmpty() && prodYmd.isEmpty()) return "";
        StringBuilder inner = new StringBuilder();
        if (!lot.isEmpty()) inner.append("L:").append(lot);
        if (!prodYmd.isEmpty()) {
            if (inner.length() > 0) inner.append("|");
            inner.append("P:").append(prodYmd);
        }
        if (!expYmd.isEmpty()) {
            if (inner.length() > 0) inner.append("|");
            inner.append("S:").append(expYmd);
        }
        return "{" + inner + "}";
    }

    /**
     * Formatta il codice per la trasmissione al PC: accoda l'eventuale blocco lotto/scadenza
     * manuale {L:...|S:...} e la descrizione fra doppi asterischi prima del terminatore.
     */
    public String formatWireWithMetadata(String raw, String fmt, long timeMs, String description, String lotCode, String expiryIso, String productionIso) {
        String base = formatWire(raw, fmt, timeMs);
        StringBuilder suffix = new StringBuilder();
        suffix.append(buildLotMetadataMarker(lotCode, expiryIso, productionIso));
        String desc = description == null ? "" : description.trim();
        if (desc.length() > 200) desc = desc.substring(0, 200);
        if (!desc.isEmpty()) suffix.append("**").append(desc).append("**");
        if (suffix.length() == 0) return base;
        String term = terminatorWire();
        if (!term.isEmpty() && base.endsWith(term)) {
            return base.substring(0, base.length() - term.length()) + suffix + term;
        }
        return base + suffix;
    }

    public static int effectiveQuantity(Record r) {
        if (r == null) return 1;
        String raw = r.raw == null ? "" : r.raw;
        Gs1Parser.Result p = Gs1Parser.parse(raw);
        if (p.gs1 && p.fields != null && !p.fields.isEmpty()) {
            if (p.quantity != null && !p.quantity.trim().isEmpty()) {
                try {
                    return clampQty(Integer.parseInt(p.quantity.trim()));
                } catch (Exception ignored) {
                    return 1;
                }
            }
            return 1;
        }
        return clampQty(r.quantity);
    }

    /** Risultato dell'elaborazione di una lettura. */
    public static final class Outcome {
        public String kind = "config";   // config | data | stored | upload | ignored
        public String status = ST_CONFIG;
        public String commandLabel = "";
        public String group = "";
        public String message = "";
        public String raw = "";
        public String format = "";
        /** Forma esatta inviata al PC (null se nulla e' stato inviato). */
        public String wire;
        public long time;
        /** Se valorizzato: trasmissione multipla (Carica tutti i codici). */
        public List<WireItem> items;
        public boolean awaitingAck;
        public boolean stored;
        public boolean pairingStarted;
        /** none | ok | error | stored | config */
        public String beep = "none";
        public int ledFlashes;
        public boolean ledBlueBlink;
        public boolean vibrate;
        public int records;
        /** true quando il comando ha svuotato la memoria (%%SpecCode18): vanno cancellate anche le foto locali. */
        public boolean memoryCleared;
    }

    private static final class Pending {
        final String kind;
        final StringBuilder buffer = new StringBuilder();
        long startedAt;

        Pending(String kind, long startedAt) {
            this.kind = kind;
            this.startedAt = startedAt;
        }
    }

    public Settings settings = new Settings();
    public final List<Record> memory = new ArrayList<Record>();
    /** Descrizioni articolo per prodotto (chiave GTIN per GS1, codice letto per gli altri), persistenti. */
    public final Map<String, String> productDescriptions = new LinkedHashMap<String, String>();
    public int battery = 100;
    public int scans = 0;
    public boolean pairingActive = false;
    private Pending pending;

    public TeraEngine() {}

    /* ==================== stato / persistenza ==================== */

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("settings", settings.toMap());
        List<Object> mem = new ArrayList<Object>();
        for (Record r : memory) {
            Map<String, Object> rm = new LinkedHashMap<String, Object>();
            rm.put("raw", r.raw);
            rm.put("format", r.format);
            rm.put("time", r.time);
            rm.put("quantity", effectiveQuantity(r));
            rm.put("description", r.description == null ? "" : r.description);
            rm.put("lotCode", r.lotCode == null ? "" : r.lotCode);
            rm.put("expiryDate", r.expiryDate == null ? "" : r.expiryDate);
            rm.put("productionDate", r.productionDate == null ? "" : r.productionDate);
            mem.add(rm);
        }
        m.put("memory", mem);
        m.put("battery", battery);
        m.put("scans", scans);
        Map<String, Object> descMap = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, String> e : productDescriptions.entrySet()) {
            descMap.put(e.getKey(), e.getValue() == null ? "" : e.getValue());
        }
        m.put("descriptions", descMap);
        return m;
    }

    public void fromMap(Map<String, Object> m) {
        if (m == null) return;
        settings.fromMap(MiniJson.obj(m, "settings"));
        memory.clear();
        List<Object> mem = MiniJson.list(m, "memory");
        if (mem != null) {
            for (Object o : mem) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked")
                Map<String, Object> rm = (Map<String, Object>) o;
                Record r = new Record();
                r.raw = MiniJson.str(rm, "raw", "");
                // pulizia dei record salvati da versioni precedenti: il GS iniziale (FNC1) non e' un dato
                while (r.raw.startsWith("\u001d")) r.raw = r.raw.substring(1);
                r.format = MiniJson.str(rm, "format", "MANUAL");
                r.time = MiniJson.lng(rm, "time", 0);
                r.quantity = clampQty(MiniJson.integer(rm, "quantity", 1));
                String desc = MiniJson.str(rm, "description", "");
                if (desc.length() > 200) desc = desc.substring(0, 200);
                r.description = desc;
                String lot = MiniJson.str(rm, "lotCode", "").trim();
                if (lot.length() > 40) lot = lot.substring(0, 40);
                r.lotCode = lot;
                String exp = MiniJson.str(rm, "expiryDate", "").trim();
                r.expiryDate = isIsoDate(exp) ? exp : "";
                String prod = MiniJson.str(rm, "productionDate", "").trim();
                r.productionDate = isIsoDate(prod) ? prod : "";
                if (memory.size() < MEMORY_CAPACITY) memory.add(r);
            }
        }
        battery = Math.max(0, Math.min(100, MiniJson.integer(m, "battery", 100)));
        scans = Math.max(0, MiniJson.integer(m, "scans", 0));
        productDescriptions.clear();
        Map<String, Object> descMap = MiniJson.obj(m, "descriptions");
        if (descMap != null) {
            for (Map.Entry<String, Object> e : descMap.entrySet()) {
                String val = e.getValue() == null ? "" : String.valueOf(e.getValue()).trim();
                if (val.length() > 200) val = val.substring(0, 200);
                productDescriptions.put(String.valueOf(e.getKey()), val);
            }
        }
        // Le descrizioni salvate nei singoli record (versioni precedenti) restano come ripiego
        // in recordDescription() finche' il prodotto non ha una descrizione in productDescriptions.
        pending = null;
        pairingActive = false;
    }

    public String pendingKind() {
        return pending == null ? null : pending.kind;
    }

    public String pendingBuffer() {
        return pending == null ? "" : pending.buffer.toString();
    }

    public void cancelPending() {
        pending = null;
    }

    public void chargeBattery() {
        battery = 100;
        scans = 0;
    }

    /** Rimuove dalla memoria flash il record in posizione index (azione dell'interfaccia dell'emulatore). */
    public boolean removeRecord(int index) {
        if (index < 0 || index >= memory.size()) return false;
        Record removed = memory.remove(index);
        if (removed != null) {
            String key = productKey(removed.raw);
            boolean stillUsed = false;
            for (Record r : memory) {
                if (key.equals(productKey(r.raw))) {
                    stillUsed = true;
                    break;
                }
            }
            if (!stillUsed) productDescriptions.remove(key);
        }
        return true;
    }

    private void countScan() {
        scans++;
        battery = Math.max(5, 100 - (scans / 25));
    }

    /* ==================== elaborazione ==================== */

    public Outcome process(Input in) {
        long now = in.time > 0 ? in.time : System.currentTimeMillis();
        String raw = in.text == null ? "" : in.text;
        // Il marcatore FNC1 iniziale delle simbologie GS1 (Data Matrix GS1 / QR GS1) viene restituito
        // da ZXing come GS (0x1D) all'inizio: NON fa parte dei dati. Va tolto subito, cosi' il codice
        // visualizzato, memorizzato e trasmesso al PC coincidono.
        while (raw.startsWith("\u001d")) raw = raw.substring(1);
        // Nessun a capo intermedio: eventuali CR/LF dentro il codice vengono tolti; il terminatore
        // impostato (LF & CR di default) manda a capo una sola volta al termine di ogni lettura.
        raw = raw.replace("\r", "").replace("\n", "");
        // Descrizione articolo fra doppi asterischi (es. 80725497**cammello a colori**):
        // il marcatore viene tolto dal codice, il testo diventa la descrizione del prodotto.
        DescriptionParse dp = parseEmbeddedDescription(raw);
        raw = dp.code;
        String embeddedDesc = dp.description;
        String fmt = in.format == null || in.format.isEmpty() ? "MANUAL" : in.format;
        String trimmed = raw.trim();
        String key = trimmed.toUpperCase(Locale.ROOT);
        int appendixVal = appendixValue(key);

        // Timeout programmazione (20 s, pag. 2 del manuale): esce automaticamente dalla modalita' di programmazione.
        if (pending != null && now - pending.startedAt > PROGRAMMING_TIMEOUT_MS) {
            if ("prefix".equals(pending.kind)) settings.prefix = pending.buffer.toString();
            else if ("suffix".equals(pending.kind)) settings.suffix = pending.buffer.toString();
            // per hide_first/hide_last la scadenza annulla la programmazione senza modifiche
            pending = null;
        }

        if (pending != null && ("prefix".equals(pending.kind) || "suffix".equals(pending.kind))) {
            return handlePrefixSuffix(raw, fmt, key, appendixVal, now, embeddedDesc);
        }
        if (pending != null && ("hide_first".equals(pending.kind) || "hide_last".equals(pending.kind))) {
            return handleHide(raw, fmt, key, appendixVal, now, embeddedDesc);
        }
        return processNormal(raw, fmt, key, appendixVal, now, embeddedDesc);
    }

    private Outcome handlePrefixSuffix(String raw, String fmt, String key, int appendixVal, long now, String embeddedDesc) {
        boolean isPrefix = "prefix".equals(pending.kind);
        String cmdName = isPrefix ? "Add Prefix" : "Add Suffix";
        if (appendixVal >= 1 && appendixVal <= 127) {
            if (pending.buffer.length() < MAX_PREFIX_LEN) pending.buffer.append((char) appendixVal);
            pending.startedAt = now;
            Outcome o = baseOutcome("config", ST_CONFIG, raw, fmt, now);
            o.commandLabel = cmdName;
            o.group = "Prefisso e suffisso";
            o.beep = "config";
            o.ledFlashes = 1;
            o.vibrate = settings.vibration;
            o.message = "Carattere aggiunto: " + charDescription(appendixVal) + ". " + (isPrefix ? "Prefisso" : "Suffisso")
                    + " in programmazione (" + pending.buffer.length() + "/" + MAX_PREFIX_LEN + "): \"" + escapeVisible(pending.buffer.toString())
                    + "\". Scansiona altri caratteri dell'Appendice e poi «" + cmdName + "» per confermare; un codice normale annulla la configurazione.";
            return o;
        }
        boolean addPrefix = "%%SPECCODE9A".equals(key);
        boolean addSuffix = "%%SPECCODE9B".equals(key);
        if (addPrefix || addSuffix) {
            String value = pending.buffer.toString();
            if (isPrefix) settings.prefix = value;
            else settings.suffix = value;
            Outcome o = baseOutcome("config", ST_CONFIG, raw, fmt, now);
            o.group = "Prefisso e suffisso";
            o.vibrate = settings.vibration;
            if (addPrefix == isPrefix) {
                pending = null;
                o.commandLabel = cmdName;
                o.beep = "config";
                o.ledFlashes = 2;
                o.message = (isPrefix ? "Prefisso" : "Suffisso") + " impostato: \"" + escapeVisible(value) + "\" (" + value.length() + " caratteri).";
                return o;
            }
            // Add Prefix seguito da Add Suffix (o viceversa): conferma il primo e apre il secondo.
            pending = new Pending(addPrefix ? "prefix" : "suffix", now);
            o.commandLabel = addPrefix ? "Add Prefix" : "Add Suffix";
            o.beep = "config";
            o.ledFlashes = 1;
            o.message = (isPrefix ? "Prefisso" : "Suffisso") + " impostato: \"" + escapeVisible(value) + "\". Ora scansiona i caratteri dell'Appendice per "
                    + (addPrefix ? "il prefisso" : "il suffisso") + ", poi «" + (addPrefix ? "Add Prefix" : "Add Suffix") + "» per confermare.";
            return o;
        }
        // Codice normale senza caratteri dell'Appendice: cancella la configurazione in corso e prosegue.
        if (isPrefix) settings.prefix = "";
        else settings.suffix = "";
        pending = null;
        String note = "Configurazione " + (isPrefix ? "del prefisso" : "del suffisso") + " cancellata (codice normale senza caratteri dell'Appendice). ";
        Outcome o = processNormal(raw, fmt, key, appendixVal, now, embeddedDesc);
        o.message = note + o.message;
        return o;
    }

    private Outcome handleHide(String raw, String fmt, String key, int appendixVal, long now, String embeddedDesc) {
        boolean first = "hide_first".equals(pending.kind);
        boolean isA0 = "%%SPECCODEA0".equals(key);
        boolean isA1 = "%%SPECCODEA1".equals(key);
        if (isA0 || isA1) {
            if ((first && isA0) || (!first && isA1)) {
                if (first) settings.hideFirst = 0;
                else settings.hideLast = 0;
                pending = null;
                Outcome o = baseOutcome("config", ST_CONFIG, raw, fmt, now);
                o.commandLabel = first ? "Nascondi i primi caratteri" : "Nascondi gli ultimi caratteri";
                o.group = "Caratteri nascosti";
                o.beep = "config";
                o.ledFlashes = 2;
                o.vibrate = settings.vibration;
                o.message = (first ? "Primi" : "Ultimi") + " caratteri da nascondere azzerati (nessuna cifra selezionata).";
                return o;
            }
            pending = new Pending(isA0 ? "hide_first" : "hide_last", now);
            Outcome o = baseOutcome("config", ST_CONFIG, raw, fmt, now);
            o.commandLabel = isA0 ? "Nascondi i primi caratteri" : "Nascondi gli ultimi caratteri";
            o.group = "Caratteri nascosti";
            o.beep = "config";
            o.ledFlashes = 1;
            o.message = "Programmazione caratteri nascosti: scansiona quante cifre nascondere («1 cifra»..«16 cifre» = %%01..%%10).";
            return o;
        }
        if (appendixVal >= 1 && appendixVal <= MAX_HIDE) {
            if (first) settings.hideFirst = appendixVal;
            else settings.hideLast = appendixVal;
            pending = null;
            Outcome o = baseOutcome("config", ST_CONFIG, raw, fmt, now);
            o.commandLabel = first ? "Nascondi i primi caratteri" : "Nascondi gli ultimi caratteri";
            o.group = "Caratteri nascosti";
            o.beep = "config";
            o.ledFlashes = 2;
            o.vibrate = settings.vibration;
            o.message = (first ? "Primi " : "Ultimi ") + appendixVal + " caratteri nascosti nell'uscita verso il PC.";
            return o;
        }
        // Codice normale senza cifre: azzera l'impostazione e prosegue.
        if (first) settings.hideFirst = 0;
        else settings.hideLast = 0;
        pending = null;
        String note = "Impostazione «nascondi " + (first ? "primi" : "ultimi") + " caratteri» azzerata (nessuna cifra selezionata). ";
        Outcome o = processNormal(raw, fmt, key, appendixVal, now, embeddedDesc);
        o.message = note + o.message;
        return o;
    }

    private Outcome processNormal(String raw, String fmt, String key, int appendixVal, long now, String embeddedDesc) {
        CommandCatalog.Entry e = CommandCatalog.find(key);
        if (e != null) return execute(e, raw, fmt, now);

        if (appendixVal >= 1 && appendixVal <= 127) {
            Outcome o = baseOutcome("config", ST_CONFIG_ERROR, raw, fmt, now);
            o.commandLabel = "Carattere dell'Appendice";
            o.group = "Prefisso e suffisso";
            o.beep = "error";
            o.ledFlashes = 3;
            o.message = "Codice carattere dell'Appendice (" + charDescription(appendixVal) + ") senza comando di programmazione attivo: si usa solo dopo «Add Prefix», «Add Suffix» o «Nascondi i primi/ultimi caratteri».";
            return o;
        }

        String trimmed = raw.trim();
        boolean manual = "MANUAL".equalsIgnoreCase(fmt);
        if (!manual && !isFormatEnabled(settings, fmt)) {
            Outcome o = baseOutcome("ignored", ST_IGNORED, raw, fmt, now);
            o.group = "Lettura";
            o.beep = "none";
            o.message = "Simbologia " + formatLabel(fmt) + " disabilitata: il lettore non avrebbe decodificato il codice.";
            return o;
        }

        // Descrizione articolo dal marcatore **...**: aggiorna il prodotto (sovrascrive la precedente);
        // se il codice non specifica alcuna descrizione resta quella gia' salvata per il prodotto.
        if (embeddedDesc != null && !embeddedDesc.isEmpty()) {
            String pkey = productKey(raw);
            productDescriptions.put(pkey, embeddedDesc);
            for (Record mr : memory) {
                if (pkey.equals(productKey(mr.raw))) mr.description = embeddedDesc;
            }
        }

        if ("storage".equals(settings.mode)) {
            if (memory.size() >= MEMORY_CAPACITY) {
                Outcome o = baseOutcome("data", ST_MEMORY_FULL, raw, fmt, now);
                o.beep = "error";
                o.ledFlashes = 3;
                o.records = memory.size();
                o.message = "Memoria flash piena (" + MEMORY_CAPACITY + " record): 3 bip a bassa frequenza e LED verde lampeggiante 3 volte. Il codice non e' stato memorizzato.";
                return o;
            }
            Record r = new Record();
            r.raw = raw;
            r.format = fmt;
            r.time = now;
            String pkey = productKey(raw);
            r.description = productDescriptions.containsKey(pkey)
                    ? (productDescriptions.get(pkey) == null ? "" : productDescriptions.get(pkey))
                    : "";
            memory.add(r);
            countScan();
            Outcome o = baseOutcome("stored", ST_STORED, raw, fmt, now);
            o.group = "Memorizzazione";
            o.beep = "stored";
            o.ledFlashes = 1;
            o.vibrate = settings.vibration;
            o.stored = true;
            o.wire = formatWireWithDescription(raw, fmt, now, descriptionForRaw(raw));
            o.records = memory.size();
            o.message = "Modalita' di memorizzazione: codice salvato nella memoria flash (" + memory.size() + " record). Breve bip da basso ad alto, LED verde 1 volta. Verra' trasmesso al PC con «Carica tutti i codici».";
            return o;
        }

        // Tempo reale: il codice va trasmesso subito al ricevitore.
        Outcome o = baseOutcome("data", ST_PENDING, raw, fmt, now);
        o.group = "Tempo reale";
        o.wire = formatWireWithDescription(raw, fmt, now, descriptionForRaw(raw));
        o.awaitingAck = true;
        o.records = memory.size();
        o.message = "Trasmissione al PC in corso…";
        return o;
    }

    private Outcome execute(CommandCatalog.Entry e, String raw, String fmt, long now) {
        Outcome o = baseOutcome("config", ST_CONFIG, raw, fmt, now);
        o.commandLabel = e.label;
        o.group = e.group;
        switch (e.action) {
            case "set": {
                boolean ok = settings.set(e.field, e.value);
                if (!ok) {
                    o.status = ST_CONFIG_ERROR;
                    o.beep = "error";
                    o.ledFlashes = 3;
                    o.message = "Campo di configurazione sconosciuto: " + e.field;
                    return o;
                }
                o.beep = "config";
                o.ledFlashes = 2;
                o.vibrate = settings.vibration;
                o.message = describeSet(e.field, e.value, e.label);
                o.records = memory.size();
                return o;
            }
            case "all_sym": {
                String[] parts = e.value.split(":");
                String scope = parts[0];
                boolean on = "true".equals(parts[1]);
                int n = 0;
                for (String k : Settings.SYM_KEYS) {
                    boolean match = "all".equals(scope) || ("1d".equals(scope) != Settings.is2D(k));
                    if (match) {
                        settings.sym.put(k, on);
                        n++;
                    }
                }
                o.beep = "config";
                o.ledFlashes = 2;
                o.vibrate = settings.vibration;
                o.message = e.label + ": " + n + " simbologie " + (on ? "abilitate" : "disabilitate") + ".";
                return o;
            }
            case "factory_default": {
                settings.resetToDefaults();
                pending = null;
                pairingActive = false;
                o.beep = "config";
                o.ledFlashes = 2;
                o.records = memory.size();
                o.message = "Impostazioni predefinite di fabbrica ripristinate (memoria flash non modificata: " + memory.size() + " record).";
                return o;
            }
            case "firmware": {
                o.wire = FW_RESPONSE + terminatorWire();
                o.awaitingAck = true;
                o.status = ST_PENDING;
                o.message = "Il lettore trasmette al PC la versione del firmware: " + FW_RESPONSE;
                return o;
            }
            case "pairing": {
                pairingActive = true;
                o.pairingStarted = true;
                o.ledBlueBlink = true;
                o.beep = "config";
                o.ledFlashes = 0;
                o.message = "Accoppiamento del ricevitore: il LED blu lampeggia finche' il ricevitore USB virtuale non risponde.";
                return o;
            }
            case "query_records": {
                o.wire = "Record totali: " + memory.size() + terminatorWire();
                o.awaitingAck = true;
                o.status = ST_PENDING;
                o.records = memory.size();
                o.message = "Il lettore trasmette al PC il numero totale di codici in memoria flash: " + memory.size() + ".";
                return o;
            }
            case "query_battery": {
                o.wire = "Livello batteria: " + battery + "%" + terminatorWire();
                o.awaitingAck = true;
                o.status = ST_PENDING;
                o.message = "Il lettore trasmette al PC il livello della batteria: " + battery + "%.";
                return o;
            }
            case "upload_all": {
                if (memory.isEmpty()) {
                    o.beep = "config";
                    o.ledFlashes = 2;
                    o.records = 0;
                    o.message = "Memoria flash vuota: nessun codice da caricare.";
                    return o;
                }
                o.kind = "upload";
                o.status = ST_PENDING;
                o.awaitingAck = true;
                o.items = new ArrayList<WireItem>();
                int idx = 1;
                int total = memory.size();
                for (Record r : memory) {
                    WireItem w = new WireItem();
                    w.raw = r.raw;
                    w.format = r.format;
                    w.time = r.time;
                    w.wire = formatWireWithMetadata(r.raw, r.format, r.time, recordDescription(r), r.lotCode, r.expiryDate, r.productionDate);
                    w.quantity = effectiveQuantity(r);
                    w.label = "Record " + idx + "/" + total;
                    o.items.add(w);
                    idx++;
                }
                o.records = total;
                o.message = "Carica tutti i codici: trasferimento al PC di " + total + " codici memorizzati; i codici restano in memoria.";
                return o;
            }
            case "clear_memory": {
                int n = memory.size();
                memory.clear();
                productDescriptions.clear();
                o.beep = "config";
                o.ledFlashes = 2;
                o.records = 0;
                o.memoryCleared = true;
                o.message = "Cancella tutti i codici: memoria flash svuotata (" + n + " codici eliminati senza trasmetterli al PC).";
                return o;
            }
            case "prefix":
            case "suffix": {
                pending = new Pending(e.action, now);
                o.beep = "config";
                o.ledFlashes = 1;
                o.message = "Programmazione " + ("prefix".equals(e.action) ? "prefisso" : "suffisso")
                        + ": scansiona i caratteri dall'Appendice 1 (%%20..%%7F) o 2 (%%01..%%1F), massimo 32. Conferma con «"
                        + ("prefix".equals(e.action) ? "Add Prefix" : "Add Suffix")
                        + "»; un codice normale annulla la configurazione.";
                return o;
            }
            case "hide_first":
            case "hide_last": {
                pending = new Pending(e.action, now);
                o.beep = "config";
                o.ledFlashes = 1;
                o.message = "Programmazione caratteri nascosti: scansiona il numero di cifre da nascondere («1 cifra»..«16 cifre» = %%01..%%10).";
                return o;
            }
            default:
                o.status = ST_CONFIG_ERROR;
                o.beep = "error";
                o.ledFlashes = 3;
                o.message = "Azione di configurazione non gestita: " + e.action;
                return o;
        }
    }

    /**
     * Completa un esito in attesa di trasmissione (ack del ricevitore USB virtuale).
     * Applica i bip/LED previsti dal manuale: successo = bip + LED verde 1 volta;
     * fallimento = 3 bip a bassa frequenza + LED verde lampeggiante 3 volte.
     */
    public void complete(Outcome o, boolean success) {
        if (o == null || !o.awaitingAck) return;
        o.awaitingAck = false;
        if (success) {
            o.status = ST_DELIVERED;
            o.beep = "ok";
            o.ledFlashes = 1;
            o.vibrate = settings.vibration;
            if ("upload".equals(o.kind)) {
                // Carica tutti i codici: i record vengono inviati al PC ma RESTANO in memoria flash
                // (si cancellano solo con %%SpecCode18 o con la ✕ nel riquadro MEMORIA dell'app).
                int transferred = o.records;
                o.records = memory.size();
                o.message = "Carica tutti i codici: " + transferred + " codici trasferiti al PC; la memoria flash non viene svuotata ("
                        + memory.size() + " record restano in memoria). Bip di conferma e LED verde 1 volta.";
            } else if ("data".equals(o.kind)) {
                countScan();
                o.records = memory.size();
                o.message = "Trasmesso al PC in tempo reale. Al termine della trasmissione: bip e LED verde 1 volta.";
            } else {
                o.records = memory.size();
                o.message = o.message + " Trasmesso al PC: bip e LED verde 1 volta.";
            }
        } else {
            o.status = ST_FAILED;
            o.beep = "error";
            o.ledFlashes = 3;
            o.vibrate = settings.vibration;
            if ("upload".equals(o.kind)) {
                o.records = memory.size();
                o.message = "Carica tutti i codici non riuscito (ricevitore non raggiungibile): 3 bip a bassa frequenza e LED verde lampeggiante 3 volte. I " + memory.size() + " codici restano in memoria.";
            } else if ("data".equals(o.kind)) {
                o.records = memory.size();
                o.message = "Trasmissione non riuscita (ricevitore non collegato o nessuna conferma): 3 bip a bassa frequenza e LED verde lampeggiante 3 volte. Il codice non e' stato trasmesso.";
            } else {
                o.records = memory.size();
                o.message = "Trasmissione della risposta non riuscita: 3 bip a bassa frequenza e LED verde lampeggiante 3 volte.";
            }
        }
    }

    private Outcome baseOutcome(String kind, String status, String raw, String fmt, long now) {
        Outcome o = new Outcome();
        o.kind = kind;
        o.status = status;
        o.raw = raw;
        o.format = fmt;
        o.time = now;
        o.records = memory.size();
        return o;
    }

    private String describeSet(String field, String value, String label) {
        switch (field) {
            case "mode":
                return "storage".equals(value)
                        ? "Modalita' di memorizzazione attiva: i codici letti vengono salvati nella memoria flash e caricati in seguito con «Carica tutti i codici» (%%SpecCode16)."
                        : "Modalita' in tempo reale attiva: i codici vengono trasmessi subito al dispositivo host senza ritardo.";
            case "iface":
                return "usb-com".equals(value)
                        ? "Interfaccia impostata su USB-COM (COM virtuale): il lettore puo' funzionare come porta seriale."
                        : "Interfaccia impostata su 2.4G Wireless: collegamento con il ricevitore USB virtuale.";
            case "layout":
                return "Layout paese della tastiera impostato: " + value + ".";
            case "buzzer":
                return "Volume del cicalino impostato: " + Settings.buzzerLabel(value) + ".";
            case "sleep":
                return "Timer sonno impostato: " + Settings.sleepLabel(value) + ".";
            case "conversion":
                return "Conversione tastiera impostata: " + Settings.conversionLabel(value) + ".";
            case "gs":
                return "Sostituzione GS " + (settings.gs ? "attiva: il carattere GS (0x1D) nei dati viene trasmesso al PC." : "disattivata: il carattere GS (0x1D) viene rimosso dai dati prima della trasmissione.");
            case "codeId":
                return "Prefisso Codice ID " + (settings.codeId ? "attivo: ogni codice trasmesso e' preceduto dal carattere ID della simbologia (es. j per Code 128, s per QR)." : "disattivato.");
            case "terminator":
                return "Terminatore impostato: " + Settings.terminatorLabel(value) + ".";
            case "timestamp":
                return "Timestamp: " + Settings.timestampLabel(value) + ".";
            case "trigger":
                return "Modalita' di scansione: " + Settings.describeValue("trigger", value) + ".";
            case "sensitivity":
                return "Sensibilita' (modalita' sensore): " + Settings.sensitivityLabel(value) + ".";
            case "readInterval":
                return "Stesso intervallo di tempo di lettura dei codici a barre: " + value + " ms.";
            case "video":
                return "Video all'indietro: " + Settings.describeValue("video", value) + ".";
            case "escapeSet":
                return "Set di caratteri di escape " + value + " selezionato: " + EscapeChart.SET_NAMES[settings.escapeSet] + ".";
            default:
                if (field.startsWith("sym.")) {
                    return label + " — simbologia " + (settings.sym(field.substring(4)) ? "abilitata" : "disabilitata") + ".";
                }
                if (field.startsWith("opt.")) {
                    return label + " — impostato: " + Settings.optValueLabel(field.substring(4), settings.opt.get(field.substring(4))) + ".";
                }
                return label + " applicato.";
        }
    }

    /* ==================== formattazione uscita ("wire") ==================== */

    public String terminatorWire() {
        switch (settings.terminator) {
            case "lf": return "\n";
            case "cr": return "\r";
            case "tab": return "\t";
            case "lfcr": return "\r\n";
            default: return "";
        }
    }

    public String timestampText(long timeMs) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ITALY).format(new Date(timeMs));
    }

    /** Trasforma il codice letto nella forma esatta inviata al PC (prefisso, ID, conversioni, suffisso, terminatore). */
    public String formatWire(String raw, String fmt, long timeMs) {
        String data = raw == null ? "" : raw;
        data = applySymbologyOptions(data, fmt);
        // Nessuna normalizzazione/riordino: il codice trasmesso e' quello letto, nell'ordine originale,
        // con i soli settaggi ammessi dal manuale (Sostituzione GS Off toglie il carattere GS 0x1D,
        // terminatore secondo l'impostazione, es. Nessuno per restare su un'unica riga senza Invio).
        if (!settings.gs) data = data.replace("\u001d", "");
        data = applyConversion(data);
        if (settings.hideFirst > 0) data = data.length() > settings.hideFirst ? data.substring(settings.hideFirst) : "";
        if (settings.hideLast > 0) data = data.length() > settings.hideLast ? data.substring(0, data.length() - settings.hideLast) : "";

        String body = data;
        if (settings.codeId) {
            String id = codeIdFor(fmt);
            if (!id.isEmpty()) body = id + body;
        }
        if ("prefix".equals(settings.timestamp)) body = timestampText(timeMs) + " " + body;
        else if ("after".equals(settings.timestamp)) body = body + " " + timestampText(timeMs);

        String pre = expandControls(settings.prefix, settings.escapeSet);
        String suf = expandControls(settings.suffix, settings.escapeSet);
        return pre + body + suf + terminatorWire();
    }

    /** Espande i caratteri di controllo (1..31) di prefisso/suffisso secondo il set di escape scelto. */
    public static String expandControls(String s, int escapeSet) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 1 && c <= 31) sb.append(EscapeChart.wireForControl(escapeSet, c));
            else sb.append(c);
        }
        return sb.toString();
    }

    /** Dettaglio dei tasti emessi per i caratteri di controllo di una stringa (per la UI). */
    public static String controlsDetail(String s, int escapeSet) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 1 && c <= 31) {
                String k = EscapeChart.keyName(escapeSet, c);
                if (sb.length() > 0) sb.append(", ");
                sb.append("DEC ").append((int) c).append(" -> ").append(k);
            }
        }
        return sb.toString();
    }

    private String applyConversion(String data) {
        switch (settings.conversion) {
            case "upper":
                return data.toUpperCase(Locale.ROOT);
            case "lower":
                return data.toLowerCase(Locale.ROOT);
            case "invert": {
                StringBuilder sb = new StringBuilder(data.length());
                for (int i = 0; i < data.length(); i++) {
                    char c = data.charAt(i);
                    if (Character.isUpperCase(c)) sb.append(Character.toLowerCase(c));
                    else if (Character.isLowerCase(c)) sb.append(Character.toUpperCase(c));
                    else sb.append(c);
                }
                return sb.toString();
            }
            default:
                return data;
        }
    }

    /** Opzioni e conversioni specifiche di EAN/UPC (pag. 22-34 del manuale). */
    public String applySymbologyOptions(String data, String fmt) {
        String f = fmt == null ? "" : fmt.toUpperCase(Locale.ROOT);
        if ("EAN_13".equals(f)) {
            if (!settings.optBool("ean13TransmitCheck") && data.length() == 13 && isDigits(data)) data = data.substring(0, 12);
        } else if ("EAN_8".equals(f)) {
            if (data.length() == 8 && isDigits(data)) {
                if (settings.optBool("ean8ToEan13")) data = ean8ToEan13(data);
                else if (!settings.optBool("ean8TransmitCheck")) data = data.substring(0, 7);
            }
        } else if ("UPC_A".equals(f)) {
            if (data.length() == 12 && isDigits(data)) {
                if (settings.optBool("upcaToEan13")) {
                    data = "0" + data;
                } else {
                    if (!settings.optBool("upcaSystemDigit")) data = data.substring(1);
                    if (!settings.optBool("upcaTransmitCheck") && data.length() >= 2) data = data.substring(0, data.length() - 1);
                }
            }
        } else if ("UPC_E".equals(f)) {
            if (data.length() == 8 && isDigits(data)) {
                if (settings.optBool("upceToUpca")) {
                    data = upceToUpca(data);
                } else {
                    String mid = data.substring(1, 7);
                    if (settings.optBool("upceSystemDigit")) mid = data.charAt(0) + mid;
                    if (settings.optBool("upceTransmitCheck")) mid = mid + data.charAt(7);
                    data = mid;
                }
            }
        }
        return data;
    }

    /* ==================== simbologie / Code ID ==================== */

    public static boolean isDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static int ean13CheckDigit(String first12) {
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = first12.charAt(i) - '0';
            sum += (i % 2 == 0) ? d : d * 3;
        }
        return (10 - sum % 10) % 10;
    }

    public static String ean8ToEan13(String ean8) {
        String base12 = "00000" + ean8.substring(0, 7);
        return base12 + ean13CheckDigit(base12);
    }

    /** Espansione standard UPC-E (8 cifre: sistema + 6 + check) in UPC-A a 12 cifre. */
    public static String upceToUpca(String upce) {
        if (upce == null || upce.length() != 8 || !isDigits(upce)) return upce;
        char ns = upce.charAt(0);
        String d = upce.substring(1, 7);
        char last = d.charAt(5);
        String body;
        switch (last) {
            case '0': case '1': case '2':
                body = d.substring(0, 2) + last + "0000" + d.substring(2, 5);
                break;
            case '3':
                body = d.substring(0, 3) + "00000" + d.substring(3, 5);
                break;
            case '4':
                body = d.substring(0, 4) + "00000" + d.charAt(4);
                break;
            default:
                body = d.substring(0, 5) + "0000" + last;
                break;
        }
        String first11 = ns + body;
        int sum = 0;
        for (int i = 0; i < 11; i++) {
            int dig = first11.charAt(i) - '0';
            sum += (i % 2 == 0) ? dig * 3 : dig;
        }
        int check = (10 - sum % 10) % 10;
        return first11 + check;
    }

    public static boolean isFormatEnabled(Settings s, String fmt) {
        if (fmt == null) return true;
        switch (fmt.toUpperCase(Locale.ROOT)) {
            case "MANUAL": return true;
            case "CODE_128": return s.sym("code128");
            case "CODE_39": return s.sym("code39");
            case "CODE_93": return s.sym("code93");
            case "CODABAR": return s.sym("codabar");
            case "EAN_13": return s.sym("ean_upc") && s.sym("ean13");
            case "EAN_8": return s.sym("ean_upc") && s.sym("ean8");
            case "UPC_A": return s.sym("ean_upc") && s.sym("upca");
            case "UPC_E": return s.sym("ean_upc") && s.sym("upce");
            case "ITF": return s.sym("itf");
            case "QR_CODE": return s.sym("qr");
            case "DATA_MATRIX": return s.sym("datamatrix");
            case "AZTEC": return s.sym("aztec");
            case "PDF_417": return s.sym("pdf417");
            case "MAXICODE": return s.sym("maxicode");
            case "RSS_14": return s.sym("databar_omni");
            case "RSS_EXPANDED": return s.sym("databar_expanded");
            case "UPC_EAN_EXTENSION": return s.optBool("addon2") || s.optBool("addon5");
            default: return true;
        }
    }

    /** Elenco dei formati ZXing (nomi BarcodeFormat) abilitati dalle impostazioni correnti. */
    public static List<String> enabledZxingFormats(Settings s) {
        List<String> l = new ArrayList<String>();
        if (s.sym("qr")) l.add("QR_CODE");
        if (s.sym("datamatrix")) l.add("DATA_MATRIX");
        if (s.sym("aztec")) l.add("AZTEC");
        if (s.sym("pdf417")) l.add("PDF_417");
        if (s.sym("maxicode")) l.add("MAXICODE");
        if (s.sym("ean_upc") && s.sym("ean13")) l.add("EAN_13");
        if (s.sym("ean_upc") && s.sym("ean8")) l.add("EAN_8");
        if (s.sym("ean_upc") && s.sym("upca")) l.add("UPC_A");
        if (s.sym("ean_upc") && s.sym("upce")) l.add("UPC_E");
        if (s.sym("code39")) l.add("CODE_39");
        if (s.sym("code93")) l.add("CODE_93");
        if (s.sym("itf")) l.add("ITF");
        if (s.sym("codabar")) l.add("CODABAR");
        if (s.sym("databar_omni")) l.add("RSS_14");
        if (s.sym("databar_expanded")) l.add("RSS_EXPANDED");
        // CODE_128 e' sempre tentato: i codici di configurazione del manuale sono Code 128 (vedi isProgrammingCode).
        return l;
    }

    /** true se il testo e' un codice di configurazione o un codice carattere dell'Appendice (%%xx). */
    public static boolean isProgrammingCode(String text) {
        if (text == null) return false;
        String key = text.trim().toUpperCase(Locale.ROOT);
        if (CommandCatalog.find(key) != null) return true;
        return appendixValue(key) >= 1;
    }

    /** Valore del carattere per i codici "%%XX" dell'Appendice (1..127) oppure -1. */
    public static int appendixValue(String key) {
        if (key == null || key.length() != 4 || !key.startsWith("%%")) return -1;
        int v = 0;
        for (int i = 2; i < 4; i++) {
            char c = key.charAt(i);
            int d;
            if (c >= '0' && c <= '9') d = c - '0';
            else if (c >= 'A' && c <= 'F') d = c - 'A' + 10;
            else return -1;
            v = v * 16 + d;
        }
        return (v >= 1 && v <= 127) ? v : -1;
    }

    /** Carattere "Codice ID" del manuale (pag. 35-36) per il formato ZXing. */
    public static String codeIdFor(String fmt) {
        if (fmt == null) return "";
        switch (fmt.toUpperCase(Locale.ROOT)) {
            case "UPC_E": return "E";
            case "EAN_8": return "D";
            case "UPC_A": return "c";
            case "EAN_13": return "d";
            case "CODE_39": return "b";
            case "CODABAR": return "a";
            case "ITF": return "e";
            case "CODE_128": return "j";
            case "CODE_93": return "i";
            case "CODE_11": return "h";
            case "RSS_14": return "y";
            case "RSS_EXPANDED": return "}";
            case "PDF_417": return "r";
            case "DATA_MATRIX": return "w";
            case "AZTEC": return "z";
            case "QR_CODE": return "s";
            case "MAXICODE": return "x";
            case "MSI": return "g";
            default: return "";
        }
    }

    public static String formatLabel(String fmt) {
        if (fmt == null) return "";
        switch (fmt.toUpperCase(Locale.ROOT)) {
            case "CODE_128": return "Code 128";
            case "CODE_39": return "Code 39";
            case "CODE_93": return "Code 93";
            case "CODABAR": return "Codabar";
            case "EAN_13": return "EAN-13";
            case "EAN_8": return "EAN-8";
            case "UPC_A": return "UPC-A";
            case "UPC_E": return "UPC-E";
            case "ITF": return "Interlacciato 2 di 5 (ITF)";
            case "QR_CODE": return "QR Code";
            case "DATA_MATRIX": return "Data Matrix";
            case "AZTEC": return "Codice Azteco";
            case "PDF_417": return "PDF417";
            case "MAXICODE": return "MaxiCode";
            case "RSS_14": return "GS1 DataBar (RSS-14)";
            case "RSS_EXPANDED": return "GS1 DataBar Expanded";
            case "UPC_EAN_EXTENSION": return "Add-on UPC/EAN";
            case "MANUAL": return "Inserimento manuale";
            default: return fmt;
        }
    }

    public static String charDescription(int dec) {
        if (dec == 32) return "Spazio (DEC 32)";
        if (dec >= 33 && dec <= 126) return "'" + (char) dec + "' (DEC " + dec + ")";
        if (dec == 127) return "DEL (DEC 127)";
        return "DEC " + dec;
    }

    /** Forma visibile (con escape) dei byte inviati al PC: \r \n \t \b \f \xNN. */
    public static String escapeVisible(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\r': sb.append("\\r"); break;
                case '\n': sb.append("\\n"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\\': sb.append("\\\\"); break;
                default:
                    if (c < 0x20 || c == 0x7F) sb.append(String.format("\\x%02X", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Byte UTF-8 della forma inviata al PC in esadecimale maiuscolo ("38 30 ..."). */
    public static String hexBytes(String s) {
        if (s == null) return "";
        try {
            byte[] b = s.getBytes("UTF-8");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < b.length; i++) {
                if (i > 0) sb.append(' ');
                sb.append(String.format("%02X", b[i] & 0xFF));
            }
            return sb.toString();
        } catch (UnsupportedEncodingException e) {
            return "";
        }
    }

    public static String toHex(String s) {
        return hexBytes(s);
    }
}
