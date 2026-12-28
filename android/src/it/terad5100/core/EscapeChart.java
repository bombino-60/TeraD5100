package it.terad5100.core;

/**
 * Appendice 2 del manuale Tera D5100 (TR-UM017-IT pagg. 56-62): diagramma dei caratteri di controllo.
 * Per i caratteri DEC 1..31 e per i 5 set di escape: Set 0..Set 3 (combinazioni di tasti) e Set 4 (tasti speciali).
 */
public final class EscapeChart {
    private EscapeChart() {}

    private static final String[] SET0 = {
            "NULL", "Ctrl+B", "Ctrl+C", "*Custom Key 1", "*Custom Key2", "*Custom Key 3", "*Custom Key 4", "Back Space",
            "Tab", "Enter", "NULL", "NULL", "Enter", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10",
            "F11", "F12", "NULL", "Esc", "Alt+028", "Alt+029", "NULL", "NULL"
    };
    private static final String[] SET1 = {
            "Home", "End", "Up Arrow", "Down Arrow", "Left Arrow", "Right Arrow", "Shift+Tab", "Back Space", "Tab",
            "Enter", "NULL", "NULL", "Enter", "Page Up", "Page Down", "F11", "NULL", "NULL", "NULL", "NULL",
            "F12", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10"
    };
    private static final String[] SET2 = {
            "Ctrl+A", "Ctrl+B", "Ctrl+C", "Ctrl+D", "Ctrl+E", "Ctrl+F", "Ctrl+G", "Back Space", "Tab", "Ctrl+P",
            "Ctrl+Q", "Ctrl+R", "Enter", "Ctrl+N", "Ctrl+O", "Ctrl+P", "Ctrl+Q", "Ctrl+R", "Ctrl+S", "Ctrl+T",
            "Ctrl+U", "Ctrl+V", "Ctrl+W", "Ctrl+X", "Ctrl+Y", "Ctrl+Z", "Ctrl+[", "Ctrl+\\", "Ctrl+]", "Ctrl+^", "Ctrl+_"
    };
    private static final String[] SET3 = new String[31];
    static {
        for (int i = 0; i < 31; i++) SET3[i] = String.format("Alt+%03d", i + 1);
    }
    private static final String[] SET4 = {
            "Keypad Invio", "Cap Lock", "Freccia Destra", "Freccia alto", "NULL", "NULL", "Invio", "Freccia sinistra",
            "Tab", "Freccia giu", "Tab", "delete", "Invio", "Insert", "Esc", "F11", "Home", "Stampa schermo",
            "Back Space", "Shift tab", "F12", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10"
    };

    private static final String[][] SETS = {SET0, SET1, SET2, SET3, SET4};

    /** Nomi dei set (per la UI). */
    public static final String[] SET_NAMES = {
            "Set 0 (tasti funzione/NULL)", "Set 1 (navigazione)", "Set 2 (Ctrl+A..)", "Set 3 (Alt+0NN)", "Set 4 (tasti speciali)"
    };

    /** Simbolo/tasto emesso per il carattere di controllo DEC (1..31) nel set indicato (0..4). */
    public static String keyName(int set, int dec) {
        if (dec < 1 || dec > 31) return "NULL";
        if (set < 0 || set > 4) set = 0;
        return SETS[set][dec - 1];
    }

    /**
     * Byte/caratteri effettivamente inviati al PC (forma "wire") per un carattere di controllo
     * emesso con il set di escape indicato. I tasti che non producono un byte (frecce, F1..F12, Home,
     * Stamp, Bloc Maiusc, tasti personalizzati, Shift+Tab) restituiscono stringa vuota: il nome del
     * tasto viene comunque riportato nel dettaglio dell'emulatore.
     */
    public static String wireForControl(int set, int dec) {
        String k = keyName(set, dec);
        if ("NULL".equals(k)) return "";
        if ("Enter".equals(k) || "Invio".equals(k) || "Keypad Invio".equals(k)) return "\r";
        if ("Tab".equals(k)) return "\t";
        if ("Esc".equals(k)) return "\u001b";
        if ("Back Space".equals(k)) return "\b";
        if ("delete".equals(k)) return "\u007f";
        if (k.startsWith("Ctrl+") && k.length() == 6) {
            char c = Character.toUpperCase(k.charAt(5));
            if (c >= 'A' && c <= 'Z') return String.valueOf((char) (c - 'A' + 1));
            if (c == '[') return "\u001b";
            if (c == '\\') return "\u001c";
            if (c == ']') return "\u001d";
            if (c == '^') return "\u001e";
            if (c == '_') return "\u001f";
        }
        if (k.startsWith("Alt+") && k.length() == 7) {
            try {
                int n = Integer.parseInt(k.substring(4));
                if (n >= 0 && n <= 255) return String.valueOf((char) n);
            } catch (Exception ignored) {
                // tasto non byte
            }
        }
        return "";
    }

    /** true se il tasto produce un byte verso il PC. */
    public static boolean isByteKey(int set, int dec) {
        return !wireForControl(set, dec).isEmpty();
    }

    /** Tabella completa per la UI: per ogni DEC 1..31 i 5 simboli. */
    public static String[] allKeyNames(int dec) {
        String[] r = new String[5];
        for (int s = 0; s < 5; s++) r[s] = keyName(s, dec);
        return r;
    }
}
