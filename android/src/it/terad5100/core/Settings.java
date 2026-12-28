package it.terad5100.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Impostazioni emulate del Tera D5100 (valori predefiniti = asterischi del manuale TR-UM017-IT-ZQ).
 * Ogni campo e' modificabile tramite i codici di configurazione (vedi CommandCatalog).
 */
public final class Settings {
    public static final String[] SYM_KEYS = {
            "airline2of5", "aztec", "codabar", "code128", "code11", "code39", "code32", "code93",
            "composite", "datamatrix", "ean_upc", "ean8", "ean13", "upca", "upce",
            "databar_omni", "databar_expanded", "databar_limited", "hanxin", "hongkong2of5",
            "itf", "matrix2of5", "maxicode", "micropdf417", "microqr", "msi", "pdf417",
            "pharmacode", "qr", "qr_web", "straight2of5", "telepen"
    };

    public static final String[] SYM_LABELS = {
            "Linea aerea 2 di 5", "Codice Azteco", "Codabar", "Codice 128", "Codice 11", "Codice 39",
            "Codice 32", "Codice 93", "Composito", "Data Matrix", "EAN/UPC (famiglia)", "EAN-8", "EAN-13",
            "UPC-A", "UPC-E", "GS1 DataBar Omnidirezionale (RSS-14)", "GS1 DataBar Espanso",
            "GS1 DataBar Limitato", "Han Xin", "Hong Kong 2 di 5 (China Post)", "Interlacciato 2 di 5 (ITF)",
            "Matrice 2 di 5", "Matrice Codice (MaxiCode)", "Micro PDF417", "Micro QR", "MSI", "PDF417",
            "Pharmacode", "QR Code", "Indirizzo Web (QR)", "Dritto 2 di 5 Industriale", "Telepen"
    };

    public static final String[] OPT_KEYS = {
            "codabarControl", "codabarStartStop", "code11CheckDigits", "code11TransmitCheck",
            "code39Control", "code39FullAscii", "telepenDigital",
            "ean8TransmitCheck", "ean8ToEan13", "ean13TransmitCheck",
            "upcaTransmitCheck", "upcaSystemDigit", "upcaToEan13",
            "upceTransmitCheck", "upceSystemDigit", "upceToUpca",
            "addon2", "addon5", "addonRequired", "addonSpace"
    };

    public static final String[] OPT_LABELS = {
            "Codabar: carattere di controllo", "Codabar: trasmetti start/stop", "Codice 11: cifre di controllo",
            "Codice 11: trasmetti cifra di controllo", "Codice 39: carattere di controllo",
            "Codice 39: ASCII completo", "Telepen: Digital Telepen",
            "EAN-8: trasmetti cifra di controllo", "EAN-8 convertito in EAN-13", "EAN-13: trasmetti cifra di controllo",
            "UPC-A: trasmetti cifra di controllo", "UPC-A: trasmetti cifra di sistema", "UPC-A convertito in EAN-13",
            "UPC-E: trasmetti cifra di controllo", "UPC-E: trasmetti cifra di sistema", "UPC-E convertito in UPC-A",
            "Addenda 2 cifre", "Addenda 5 cifre", "Addenda richiesto", "Spazio prima dell'addenda"
    };

    public String mode = "realtime";
    public String iface = "2.4g";
    public boolean vibration = false;
    public String layout = "US";
    public String buzzer = "high";
    public String sleep = "30s";
    public String conversion = "off";
    public boolean gs = false;
    public boolean codeId = false;
    public boolean mirrorQr = false;
    public boolean mirrorDm = false;
    public boolean mirrorAll = false;
    public String video = "regular";
    public String terminator = "lfcr";
    public int escapeSet = 0;
    public String timestamp = "off";
    public String trigger = "manual";
    public String sensitivity = "medium";
    public int readInterval = 500;
    public boolean aimer = true;
    public boolean lights = true;
    public String prefix = "";
    public String suffix = "";
    public int hideFirst = 0;
    public int hideLast = 0;

    public final LinkedHashMap<String, Boolean> sym = new LinkedHashMap<String, Boolean>();
    public final LinkedHashMap<String, String> opt = new LinkedHashMap<String, String>();

    public Settings() {
        resetToDefaults();
    }

    public void resetToDefaults() {
        mode = "realtime";
        iface = "2.4g";
        vibration = false;
        layout = "US";
        buzzer = "high";
        sleep = "30s";
        conversion = "off";
        // Sostituzione GS Off (come il manuale): il carattere GS (0x1D) non viene trasmesso né mostrato.
        // I codici GS1/UDI sono normalizzati con gli AI tra parentesi (01/10/17/11) prima di questo passo,
        // quindi il lotto e le date restano completi; %%SpecCodeEF riattiva il mantenimento dei GS.
        gs = false;
        codeId = false;
        mirrorQr = false;
        mirrorDm = false;
        mirrorAll = false;
        video = "regular";
        terminator = "lfcr";
        escapeSet = 0;
        timestamp = "off";
        trigger = "manual";
        sensitivity = "medium";
        readInterval = 500;
        aimer = true;
        lights = true;
        prefix = "";
        suffix = "";
        hideFirst = 0;
        hideLast = 0;

        sym.clear();
        sym.put("airline2of5", false);
        sym.put("aztec", false);
        sym.put("codabar", true);
        sym.put("code128", true);
        sym.put("code11", false);
        sym.put("code39", true);
        sym.put("code32", false);
        sym.put("code93", false);
        sym.put("composite", false);
        // Nell'emulatore il Data Matrix e' attivo di default (nel manuale l'asterisco e' su Off): serve per
        // leggere i codici UDI / GS1 Data Matrix dei dispositivi medici. Si disattiva con 66B790.
        sym.put("datamatrix", true);
        sym.put("ean_upc", true);
        sym.put("ean8", true);
        sym.put("ean13", true);
        sym.put("upca", true);
        sym.put("upce", true);
        sym.put("databar_omni", false);
        sym.put("databar_expanded", false);
        sym.put("databar_limited", false);
        sym.put("hanxin", false);
        sym.put("hongkong2of5", false);
        sym.put("itf", false);
        sym.put("matrix2of5", false);
        sym.put("maxicode", false);
        sym.put("micropdf417", false);
        sym.put("microqr", false);
        sym.put("msi", false);
        sym.put("pdf417", true);
        sym.put("pharmacode", false);
        sym.put("qr", true);
        sym.put("qr_web", true);
        sym.put("straight2of5", false);
        sym.put("telepen", false);

        opt.clear();
        opt.put("codabarControl", "none");
        opt.put("codabarStartStop", "false");
        opt.put("code11CheckDigits", "1");
        opt.put("code11TransmitCheck", "false");
        opt.put("code39Control", "none");
        opt.put("code39FullAscii", "false");
        opt.put("telepenDigital", "false");
        opt.put("ean8TransmitCheck", "true");
        opt.put("ean8ToEan13", "false");
        opt.put("ean13TransmitCheck", "true");
        opt.put("upcaTransmitCheck", "true");
        opt.put("upcaSystemDigit", "true");
        opt.put("upcaToEan13", "false");
        opt.put("upceTransmitCheck", "false");
        opt.put("upceSystemDigit", "false");
        opt.put("upceToUpca", "false");
        opt.put("addon2", "false");
        opt.put("addon5", "false");
        opt.put("addonRequired", "false");
        opt.put("addonSpace", "false");
    }

    /** Symbologie 2D (usate dai comandi "Tutte le simbologie 1D/2D"). */
    public static boolean is2D(String key) {
        return "aztec".equals(key) || "composite".equals(key) || "datamatrix".equals(key) || "hanxin".equals(key)
                || "maxicode".equals(key) || "micropdf417".equals(key) || "microqr".equals(key)
                || "pdf417".equals(key) || "qr".equals(key) || "qr_web".equals(key);
    }

    public boolean sym(String key) {
        Boolean b = sym.get(key);
        return b != null && b;
    }

    public boolean optBool(String key) {
        String v = opt.get(key);
        return v != null && ("true".equalsIgnoreCase(v) || "1".equals(v));
    }

    public int optInt(String key, int def) {
        String v = opt.get(key);
        if (v == null) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception e) {
            return def;
        }
    }

    public String optStr(String key, String def) {
        String v = opt.get(key);
        return v == null ? def : v;
    }

    /** Imposta un campo (scalare, sym.* oppure opt.*). Restituisce false se il campo non esiste. */
    public boolean set(String field, String value) {
        if (field == null) return false;
        if (field.startsWith("sym.")) {
            String k = field.substring(4);
            if (!sym.containsKey(k)) return false;
            sym.put(k, parseBool(value));
            return true;
        }
        if (field.startsWith("opt.")) {
            String k = field.substring(4);
            if (!opt.containsKey(k)) return false;
            opt.put(k, normalizeOpt(k, value));
            return true;
        }
        switch (field) {
            case "mode": mode = pick(value, "realtime", "realtime", "storage"); return true;
            case "iface": iface = pick(value, "2.4g", "2.4g", "usb-com"); return true;
            case "vibration": vibration = parseBool(value); return true;
            case "layout": layout = value; return true;
            case "buzzer": buzzer = pick(value, "high", "off", "low", "medium", "high"); return true;
            case "sleep": sleep = pick(value, "30s", "30s", "1m", "2m", "5m", "10m", "30m", "immediate", "never"); return true;
            case "conversion": conversion = pick(value, "off", "off", "invert", "upper", "lower"); return true;
            case "gs": gs = parseBool(value); return true;
            case "codeId": codeId = parseBool(value); return true;
            case "mirror.qr": mirrorQr = parseBool(value); return true;
            case "mirror.dm": mirrorDm = parseBool(value); return true;
            case "mirror.all": mirrorAll = parseBool(value); return true;
            case "video": video = pick(value, "regular", "regular", "both"); return true;
            case "terminator": terminator = pick(value, "lfcr", "lf", "cr", "tab", "lfcr", "none"); return true;
            case "escapeSet": escapeSet = clamp(parseInt(value, 0), 0, 4); return true;
            case "timestamp": timestamp = pick(value, "off", "off", "prefix", "after"); return true;
            case "trigger": trigger = pick(value, "manual", "sensor", "manual"); return true;
            case "sensitivity": sensitivity = pick(value, "medium", "ultra", "high", "medium", "low"); return true;
            case "readInterval": readInterval = parseInt(value, 500); return true;
            case "aimer": aimer = parseBool(value); return true;
            case "lights": lights = parseBool(value); return true;
            default: return false;
        }
    }

    public String get(String field) {
        if (field.startsWith("sym.")) return String.valueOf(sym(field.substring(4)));
        if (field.startsWith("opt.")) return String.valueOf(opt.get(field.substring(4)));
        switch (field) {
            case "mode": return mode;
            case "iface": return iface;
            case "vibration": return String.valueOf(vibration);
            case "layout": return layout;
            case "buzzer": return buzzer;
            case "sleep": return sleep;
            case "conversion": return conversion;
            case "gs": return String.valueOf(gs);
            case "codeId": return String.valueOf(codeId);
            case "mirror.qr": return String.valueOf(mirrorQr);
            case "mirror.dm": return String.valueOf(mirrorDm);
            case "mirror.all": return String.valueOf(mirrorAll);
            case "video": return video;
            case "terminator": return terminator;
            case "escapeSet": return String.valueOf(escapeSet);
            case "timestamp": return timestamp;
            case "trigger": return trigger;
            case "sensitivity": return sensitivity;
            case "readInterval": return String.valueOf(readInterval);
            case "aimer": return String.valueOf(aimer);
            case "lights": return String.valueOf(lights);
            default: return "";
        }
    }

    private static String normalizeOpt(String key, String value) {
        switch (key) {
            case "codabarControl":
                return pick(value, "none", "none", "validate_transmit", "validate_no_transmit");
            case "code39Control":
                return pick(value, "none", "none", "validate_transmit", "validate_no_transmit");
            case "code11CheckDigits": {
                int n = parseInt(value, 1);
                return n == 2 ? "2" : "1";
            }
            default:
                return String.valueOf(parseBool(value));
        }
    }

    private static boolean parseBool(String value) {
        return value != null && ("true".equalsIgnoreCase(value.trim()) || "1".equals(value.trim()) || "on".equalsIgnoreCase(value.trim()));
    }

    private static int parseInt(String value, int def) {
        try {
            return Integer.parseInt(value == null ? "" : value.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static String pick(String value, String def, String... allowed) {
        for (String s : allowed) {
            if (s.equals(value)) return s;
        }
        return def;
    }

    /* ---------- descrizioni leggibili (UI) ---------- */

    public static String describeValue(String field, String value) {
        if (field == null) return "";
        switch (field) {
            case "mode": return "storage".equals(value) ? "Memorizzazione" : "Tempo reale";
            case "iface": return "usb-com".equals(value) ? "USB-COM (COM virtuale)" : "2.4G Wireless";
            case "vibration": return parseBool(value) ? "On" : "Off";
            case "buzzer": return buzzerLabel(value);
            case "sleep": return sleepLabel(value);
            case "conversion": return conversionLabel(value);
            case "terminator": return terminatorLabel(value);
            case "timestamp": return timestampLabel(value);
            case "trigger": return "sensor".equals(value) ? "Attivata dal sensore" : "Innesco manuale";
            case "sensitivity": return sensitivityLabel(value);
            case "video": return "both".equals(value) ? "Regolare e inverso" : "Solo regolare";
            case "escapeSet": return "Set " + value;
            case "readInterval": return value + " ms";
            case "gs": case "codeId": case "mirror.qr": case "mirror.dm": case "mirror.all": case "aimer": case "lights":
                return parseBool(value) ? "On" : "Off";
            case "layout": return value;
            default:
                if (field.startsWith("sym.")) return parseBool(value) ? "On" : "Off";
                if (field.startsWith("opt.")) return optValueLabel(field.substring(4), value);
                return value;
        }
    }

    public static String buzzerLabel(String v) {
        switch (v == null ? "" : v) {
            case "off": return "Off";
            case "low": return "Basso";
            case "medium": return "Medio";
            case "high": return "Alto";
            default: return v;
        }
    }

    public static String sleepLabel(String v) {
        switch (v == null ? "" : v) {
            case "30s": return "30 secondi";
            case "1m": return "1 minuto";
            case "2m": return "2 minuti";
            case "5m": return "5 minuti";
            case "10m": return "10 minuti";
            case "30m": return "30 minuti";
            case "immediate": return "Immediatamente";
            case "never": return "Mai";
            default: return v;
        }
    }

    public static String conversionLabel(String v) {
        switch (v == null ? "" : v) {
            case "off": return "Off";
            case "invert": return "Inverti maiuscole/minuscole";
            case "upper": return "Tutto maiuscolo";
            case "lower": return "Tutto minuscolo";
            default: return v;
        }
    }

    public static String terminatorLabel(String v) {
        switch (v == null ? "" : v) {
            case "lf": return "LF (\\n)";
            case "cr": return "CR (\\r)";
            case "tab": return "TAB (\\t)";
            case "lfcr": return "LF & CR (\\r\\n)";
            case "none": return "Nessuno";
            default: return v;
        }
    }

    public static String timestampLabel(String v) {
        switch (v == null ? "" : v) {
            case "off": return "Off";
            case "prefix": return "Prima del codice";
            case "after": return "Dopo il codice";
            default: return v;
        }
    }

    public static String sensitivityLabel(String v) {
        switch (v == null ? "" : v) {
            case "ultra": return "Ultra-alto";
            case "high": return "Alto";
            case "medium": return "Medio";
            case "low": return "Basso";
            default: return v;
        }
    }

    public static String optValueLabel(String key, String value) {
        if ("codabarControl".equals(key) || "code39Control".equals(key)) {
            if ("validate_transmit".equals(value)) return "Valida e trasmetti";
            if ("validate_no_transmit".equals(value)) return "Valida, ma non trasmetti";
            return "Nessun carattere di controllo";
        }
        if ("code11CheckDigits".equals(key)) return value + (("2".equals(value)) ? " cifre" : " cifra");
        return parseBool(value) ? "On" : "Off";
    }

    /** Etichetta compatta per il layout (es. "US", "IT"). */
    public static String layoutLabel(String code) {
        switch (code == null ? "" : code) {
            case "US": return "Stati Uniti";
            case "IT": return "Italia";
            case "IT-142": return "Italia 142";
            default: return code;
        }
    }

    public static List<String> symLabelList() {
        List<String> l = new ArrayList<String>();
        for (int i = 0; i < SYM_KEYS.length; i++) l.add(SYM_LABELS[i]);
        return l;
    }

    /* ---------- serializzazione ---------- */

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("mode", mode);
        m.put("iface", iface);
        m.put("vibration", vibration);
        m.put("layout", layout);
        m.put("buzzer", buzzer);
        m.put("sleep", sleep);
        m.put("conversion", conversion);
        m.put("gs", gs);
        m.put("codeId", codeId);
        m.put("mirrorQr", mirrorQr);
        m.put("mirrorDm", mirrorDm);
        m.put("mirrorAll", mirrorAll);
        m.put("video", video);
        m.put("terminator", terminator);
        m.put("escapeSet", escapeSet);
        m.put("timestamp", timestamp);
        m.put("trigger", trigger);
        m.put("sensitivity", sensitivity);
        m.put("readInterval", readInterval);
        m.put("aimer", aimer);
        m.put("lights", lights);
        m.put("prefix", prefix);
        m.put("suffix", suffix);
        m.put("hideFirst", hideFirst);
        m.put("hideLast", hideLast);
        Map<String, Object> s = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Boolean> e : sym.entrySet()) s.put(e.getKey(), e.getValue());
        m.put("sym", s);
        Map<String, Object> o = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, String> e : opt.entrySet()) o.put(e.getKey(), e.getValue());
        m.put("opt", o);
        return m;
    }

    public void fromMap(Map<String, Object> m) {
        if (m == null) return;
        resetToDefaults();
        set("mode", MiniJson.str(m, "mode", mode));
        set("iface", MiniJson.str(m, "iface", iface));
        vibration = MiniJson.bool(m, "vibration", vibration);
        set("layout", MiniJson.str(m, "layout", layout));
        set("buzzer", MiniJson.str(m, "buzzer", buzzer));
        set("sleep", MiniJson.str(m, "sleep", sleep));
        set("conversion", MiniJson.str(m, "conversion", conversion));
        gs = MiniJson.bool(m, "gs", gs);
        codeId = MiniJson.bool(m, "codeId", codeId);
        mirrorQr = MiniJson.bool(m, "mirrorQr", mirrorQr);
        mirrorDm = MiniJson.bool(m, "mirrorDm", mirrorDm);
        mirrorAll = MiniJson.bool(m, "mirrorAll", mirrorAll);
        set("video", MiniJson.str(m, "video", video));
        set("terminator", MiniJson.str(m, "terminator", terminator));
        escapeSet = clamp(MiniJson.integer(m, "escapeSet", escapeSet), 0, 4);
        set("timestamp", MiniJson.str(m, "timestamp", timestamp));
        set("trigger", MiniJson.str(m, "trigger", trigger));
        set("sensitivity", MiniJson.str(m, "sensitivity", sensitivity));
        readInterval = MiniJson.integer(m, "readInterval", readInterval);
        aimer = MiniJson.bool(m, "aimer", aimer);
        lights = MiniJson.bool(m, "lights", lights);
        String p = MiniJson.str(m, "prefix", "");
        String sf = MiniJson.str(m, "suffix", "");
        prefix = p.length() > 32 ? p.substring(0, 32) : p;
        suffix = sf.length() > 32 ? sf.substring(0, 32) : sf;
        hideFirst = clamp(MiniJson.integer(m, "hideFirst", 0), 0, 16);
        hideLast = clamp(MiniJson.integer(m, "hideLast", 0), 0, 16);
        Map<String, Object> s = MiniJson.obj(m, "sym");
        if (s != null) {
            for (String k : sym.keySet()) {
                if (s.containsKey(k)) sym.put(k, MiniJson.bool(s, k, sym.get(k)));
            }
        }
        Map<String, Object> o = MiniJson.obj(m, "opt");
        if (o != null) {
            for (String k : opt.keySet()) {
                if (o.containsKey(k)) opt.put(k, normalizeOpt(k, String.valueOf(o.get(k))));
            }
        }
    }

    /** Riepilogo compatto di una riga (per l'header). */
    public String quickSummary() {
        return ("realtime".equals(mode) ? "Tempo reale" : "Memorizzazione")
                + " · " + layout.toUpperCase(Locale.ROOT) + " · " + terminator.toUpperCase(Locale.ROOT);
    }
}
