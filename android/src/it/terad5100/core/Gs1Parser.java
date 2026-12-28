package it.terad5100.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Interpretazione dei codici GS1 / UDI (Data Matrix GS1, QR GS1, codici con AI tra parentesi).
 *
 * Riconosce i dati strutturati piu' comuni nei codici farmaceutici e dei dispositivi medici:
 *   (01) GTIN / prodotto, (10) lotto, (17) scadenza, (11) data di produzione, (21) seriale,
 *   (30)/(37) quantita', (422) paese di origine, ecc.
 * Supporta sia il formato concatenato con separatori GS (0x1D) sia il formato HRI con parentesi,
 * ad esempio "(01)08000246006851(10)250241(17)300331".
 * Le date GS1 YYMMDD vengono mostrate come GG/MM/AAAA (giorno 00 = ultimo giorno del mese) e per il
 * GTIN/SSCC viene verificata la cifra di controllo. Classe pura Java (testabile su JVM e usabile in Android).
 */
public final class Gs1Parser {
    public static final class Field {
        public final String ai;
        public final String label;
        /** Valore come trasmesso nel codice (es. 300331) */
        public final String value;
        /** Valore leggibile (es. 31/03/2030) */
        public final String display;
        /** Nota su controllo/validita' (vuota se nulla) */
        public final String note;

        Field(String ai, String label, String value, String display, String note) {
            this.ai = ai;
            this.label = label;
            this.value = value;
            this.display = display == null ? "" : display;
            this.note = note == null ? "" : note;
        }
    }

    public static final class Result {
        /** true se e' stato riconosciuto almeno un AI GS1 */
        public boolean gs1;
        public final List<Field> fields = new ArrayList<Field>();
        /** Avvisi generali (es. parte non interpretata, codice non GS1) */
        public String note = "";

        // ---- riepilogo per il dettaglio in MEMORIA (solo codice, produzione, scadenza, lotto) ----
        /** Codice prodotto / GTIN (AI 01 o 02) */
        public String gtin = "";
        /** Lotto (AI 10); se contiene il prefisso data di produzione viene tolto (vedi productionFromLot) */
        public String lot = "";
        /** Data di produzione GG/MM/AAAA (AI 11 oppure ricavata dal prefisso del lotto) */
        public String productionDate = "";
        /** Data di scadenza GG/MM/AAAA (AI 17) */
        public String expiryDate = "";
        /** true se la data di produzione e' stata ricavata dal prefisso del lotto (es. 260408-0952) */
        public boolean productionFromLot = false;
        /** true se il GTIN (01) ha la cifra di controllo corretta */
        public boolean gtinCheckOk = false;
        /** AI del codice prodotto (01 oppure 02) */
        public String gtinAi = "01";
        /** true se l'intero codice e' stato interpretato come campi GS1 (nessun residuo) */
        public boolean complete = false;
        /** true se il codice era nel formato HRI con parentesi (es. (01)...(10)...) */
        public boolean parenthesized = false;
        /** Quantità AI 37 se presente (solo cifre), altrimenti stringa vuota */
        public String quantity = "";
    }

    private Gs1Parser() {
    }

    /** Interpreta il testo decodificato di un codice (Data Matrix/QR/lineare). Non restituisce null. */
    public static Result parse(String code) {
        Result r = new Result();
        if (code == null) {
            r.note = "Codice vuoto.";
            return r;
        }
        String s = code.replaceAll("[\\r\\n]+$", "").trim();
        if (s.length() >= 3 && s.charAt(0) == ']') {
            // eventuale identificatore di simbologia GS1 di 3 caratteri (es. ]d2, ]Q3, ]C1)
            char c1 = Character.toUpperCase(s.charAt(1));
            if (c1 == 'D' || c1 == 'Q' || c1 == 'C' || c1 == 'J' || c1 == 'E') s = s.substring(3).trim();
        }
        if (s.isEmpty()) {
            r.note = "Codice vuoto.";
            return r;
        }
        if (s.indexOf('(') >= 0 && s.indexOf(')') > s.indexOf('(')) {
            r.parenthesized = true;
            parseParenthesized(s, r);
        } else {
            parseSerialized(s, r);
        }
        finalizeSummary(r);
        return r;
    }

    /**
     * Riempie i campi di riepilogo usati dal dettaglio MEMORIA: GTIN, lotto, data di produzione,
     * data di scadenza. Se il codice non ha l'AI 11 (data di produzione) ma il lotto inizia con
     * una data YYMMDD seguita da un separatore (es. lotto "260408-0952"), la data di produzione
     * viene ricavata da quel prefisso e il lotto resta la parte successiva ("0952").
     */
    private static void finalizeSummary(Result r) {
        for (Field f : r.fields) {
            if (r.gtin.isEmpty() && ("01".equals(f.ai) || "02".equals(f.ai))) {
                r.gtin = f.value;
                r.gtinAi = f.ai;
                if ("01".equals(f.ai) && "Cifra di controllo OK".equals(f.note)) r.gtinCheckOk = true;
            }
            if (r.lot.isEmpty() && "10".equals(f.ai)) r.lot = f.value;
            if (r.productionDate.isEmpty() && "11".equals(f.ai) && isDisplayDate(f.display)) r.productionDate = f.display;
            if (r.expiryDate.isEmpty() && "17".equals(f.ai) && isDisplayDate(f.display)) r.expiryDate = f.display;
            if (r.quantity.isEmpty() && "37".equals(f.ai) && f.value != null && f.value.matches("\\d{1,8}")) r.quantity = f.value;
        }
        if (r.productionDate.isEmpty() && !r.lot.isEmpty()) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{6})[-/._ ]+(.+)$").matcher(r.lot);
            if (m.matches()) {
                String[] d = formatDate6(m.group(1));
                if (isDisplayDate(d[0])) {
                    r.productionDate = d[0];
                    r.productionFromLot = true;
                    r.lot = m.group(2);
                }
            }
        }
    }

    private static boolean isDisplayDate(String s) {
        return s != null && s.matches("\\d{2}/\\d{2}/\\d{4}");
    }

    /** Quantità (AI 37) presente nel codice, solo cifre; stringa vuota se assente. */
    public static String quantity(String code) {
        Result r = parse(code);
        return r.quantity == null ? "" : r.quantity;
    }

    /**
     * Imposta la quantità (AI 37) nel codice: se l'AI 37 è già presente ne sostituisce il valore,
     * altrimenti lo aggiunge in coda (con separatore GS prima di 37 se l'ultimo campo esistente è a
     * lunghezza variabile, per non fonderlo con quel campo). Mantiene il formato del codice (HRI con
     * parentesi oppure concatenato con GS). Se il codice non è GS1 lo restituisce invariato.
     */
    public static String setQuantity(String code, int qty) {
        if (code == null) return null;
        if (qty < 1) qty = 1;
        if (qty > 999999) qty = 999999;
        String q = String.valueOf(qty);
        String s = code.replaceAll("[\\r\\n]+$", "");
        Result r = parse(s);
        if (!r.gs1 || r.fields.isEmpty()) return code;
        if (s.indexOf('(') >= 0 && s.indexOf(')') > s.indexOf('(')) {
            int pos = 0;
            int n = s.length();
            while (pos < n && s.charAt(pos) == '(') {
                int close = s.indexOf(')', pos);
                if (close < 0) break;
                String ai = s.substring(pos + 1, close).trim();
                int next = s.indexOf('(', close + 1);
                int end = next < 0 ? n : next;
                if ("37".equals(ai)) {
                    return s.substring(0, close + 1) + q + s.substring(end);
                }
                pos = end;
            }
            return s + "(37)" + q;
        }
        int len = s.length();
        int pos = 0;
        boolean lastVariable = false;
        boolean any = false;
        while (pos < len) {
            if (s.charAt(pos) == '\u001d') {
                pos++;
                continue;
            }
            String ai = matchAi(s, pos);
            if (ai == null) break;
            int start = pos + ai.length();
            int fixed = fixedLength(ai);
            int end;
            boolean variable;
            if (fixed > 0) {
                if (start + fixed > len) break;
                end = start + fixed;
                pos = end;
                if (pos < len && s.charAt(pos) == '\u001d') pos++;
                variable = false;
            } else {
                int gs = s.indexOf('\u001d', start);
                end = gs < 0 ? len : gs;
                pos = gs < 0 ? len : gs + 1;
                variable = true;
            }
            any = true;
            lastVariable = variable;
            if ("37".equals(ai)) {
                return s.substring(0, start) + q + s.substring(end);
            }
        }
        if (!any) return code;
        return s + (lastVariable ? "\u001d" : "") + "37" + q;
    }

    /* ==================== formati ==================== */

    /** Formato HRI con parentesi: (01)08000246006851(10)250241(17)300331 */
    private static void parseParenthesized(String s, Result r) {
        int pos = 0;
        int n = s.length();
        int guard = 0;
        while (pos < n && guard++ < 64) {
            char c = s.charAt(pos);
            if (c != '(') break;
            int close = s.indexOf(')', pos);
            if (close < 0) {
                r.note = "Parentesi non chiusa nel codice.";
                break;
            }
            String ai = s.substring(pos + 1, close).trim();
            if (!ai.matches("\\d{2,4}") || labelFor(ai).startsWith("AI ")) {
                if (!r.fields.isEmpty()) r.note = "AI (" + ai + ") non riconosciuto: interpretazione interrotta.";
                break;
            }
            int next = s.indexOf('(', close + 1);
            String value = next < 0 ? s.substring(close + 1) : s.substring(close + 1, next);
            value = value.replace("\u001d", "").trim();
            addField(r, ai, value);
            pos = next < 0 ? n : next;
        }
        if (!r.fields.isEmpty()) {
            r.gs1 = true;
            if (pos < n) {
                String rest = s.substring(pos).trim();
                if (!rest.isEmpty()) {
                    if (rest.length() > 40) rest = rest.substring(0, 40) + "…";
                    r.note = "Parte del codice non interpretata come GS1: " + rest;
                }
            }
            r.complete = r.note.isEmpty();
        } else if (r.note.isEmpty()) {
            r.note = "Il codice non contiene dati GS1 strutturati riconosciuti.";
        }
    }

    /** Formato concatenato: 01 + 14 cifre, eventuale GS (0x1D) dopo i campi a lunghezza variabile. */
    private static void parseSerialized(String s, Result r) {
        int len = s.length();
        int pos = 0;
        int guard = 0;
        while (pos < len && guard++ < 64) {
            if (s.charAt(pos) == '\u001d') {
                pos++;
                continue;
            }
            String ai = matchAi(s, pos);
            if (ai == null) break;
            int start = pos + ai.length();
            int fixed = fixedLength(ai);
            String value;
            if (fixed > 0) {
                if (start + fixed > len) {
                    r.note = "Dati troncati per AI (" + ai + ").";
                    break;
                }
                value = s.substring(start, start + fixed);
                pos = start + fixed;
                if (pos < len && s.charAt(pos) == '\u001d') pos++;
            } else {
                int gs = s.indexOf('\u001d', start);
                if (gs < 0) {
                    value = s.substring(start);
                    pos = len;
                } else {
                    value = s.substring(start, gs);
                    pos = gs + 1;
                }
            }
            if (value.isEmpty()) {
                r.note = "Valore vuoto per AI (" + ai + ").";
                break;
            }
            addField(r, ai, value);
        }
        if (!r.fields.isEmpty()) {
            r.gs1 = true;
            if (pos < len) {
                String rest = s.substring(pos).replace("\u001d", "").trim();
                if (!rest.isEmpty()) {
                    if (rest.length() > 40) rest = rest.substring(0, 40) + "…";
                    r.note = "Parte del codice non interpretata come GS1: " + rest;
                }
            }
            r.complete = r.note.isEmpty();
        } else {
            r.note = "Il codice non contiene dati GS1 strutturati riconosciuti (nessun AI GS1 all'inizio).";
        }
    }

    /** Trova l'AI GS1 piu' lungo riconosciuto all'inizio della posizione indicata. */
    private static String matchAi(String s, int pos) {
        int[] lens = {4, 3, 2};
        for (int l : lens) {
            if (pos + l > s.length()) continue;
            String ai = s.substring(pos, pos + l);
            if (!ai.matches("\\d+")) continue;
            if (!labelFor(ai).startsWith("AI ")) return ai;
        }
        return null;
    }

    /** Lunghezza fissa dei dati per l'AI; -1 se a lunghezza variabile (terminata da GS o fine codice). */
    private static int fixedLength(String ai) {
        switch (ai) {
            case "00": return 18;
            case "01": return 14;
            case "02": return 14;
            case "11":
            case "12":
            case "13":
            case "15":
            case "16":
            case "17": return 6;
            case "20": return 2;
            case "242": return 6;
            case "255": return 13;
            case "402": return 17;
            case "410":
            case "411":
            case "412":
            case "413":
            case "414":
            case "415":
            case "416":
            case "417": return 13;
            case "422": return 3;
            case "7003": return 10;
            case "8005": return 6;
            case "8018": return 18;
            case "8111": return 4;
            default: return -1;
        }
    }

    /** Etichetta italiana dell'AI; per AI sconosciuti restituisce "AI <n>" (usato anche per il riconoscimento). */
    public static String labelFor(String ai) {
        switch (ai) {
            case "00": return "SSCC (unità logistica)";
            case "01": return "Prodotto (GTIN)";
            case "02": return "Contenuto (GTIN)";
            case "10": return "Lotto";
            case "11": return "Data di produzione";
            case "12": return "Scadenza termine (due date)";
            case "13": return "Data di confezionamento";
            case "15": return "Da consumarsi preferibilmente entro (best before)";
            case "16": return "Vendere entro (sell by)";
            case "17": return "Scadenza (use by)";
            case "20": return "Variante";
            case "21": return "Numero seriale";
            case "22": return "CPV";
            case "30": return "Quantità variabile";
            case "37": return "Quantità";
            case "240": return "ID aggiuntivo";
            case "241": return "Codice cliente";
            case "242": return "Variante MTO";
            case "243": return "PCN";
            case "250": return "Seriale secondario";
            case "251": return "Riferimento sorgente";
            case "253": return "GDTI";
            case "254": return "Componente GLN";
            case "255": return "GCN";
            case "400": return "Ordine cliente";
            case "401": return "GINC";
            case "402": return "GSIN";
            case "403": return "Codice rotta";
            case "410": return "Luogo di consegna";
            case "411": return "Luogo di fatturazione";
            case "412": return "Acquirente";
            case "413": return "Luogo di spedizione";
            case "414": return "N. ubicazione";
            case "415": return "Luogo di pagamento";
            case "416": return "Ubicazione produzione/servizio";
            case "417": return "GLN parte";
            case "420": return "CAP di consegna";
            case "421": return "CAP di consegna (ISO)";
            case "422": return "Paese di origine";
            case "7003": return "Scadenza con ora";
            case "8003": return "GRAI";
            case "8005": return "Prezzo unitario";
            case "8008": return "Data/ora produzione";
            case "8018": return "GSRN";
            case "8020": return "Riferimento pagamento";
            case "90":
            case "91":
            case "92":
            case "93":
            case "94":
            case "95":
            case "96":
            case "97":
            case "98":
            case "99": return "Uso interno";
            default: return "AI " + ai;
        }
    }

    /* ==================== interpretazione valori ==================== */

    private static void addField(Result r, String ai, String value) {
        String label = labelFor(ai);
        String display = value;
        String note = "";
        if ("11".equals(ai) || "12".equals(ai) || "13".equals(ai) || "15".equals(ai) || "16".equals(ai) || "17".equals(ai)) {
            String[] d = formatDate6(value);
            display = d[0];
            note = d[1];
        } else if ("7003".equals(ai)) {
            String[] d = formatDate10(value);
            display = d[0];
            note = d[1];
        } else if ("01".equals(ai) || "02".equals(ai)) {
            if (value.matches("\\d{14}")) {
                int expected = mod10CheckDigit(value.substring(0, 13));
                int actual = value.charAt(13) - '0';
                note = expected == actual ? "Cifra di controllo OK" : "Cifra di controllo errata (attesa " + expected + ")";
            } else {
                note = "GTIN non di 14 cifre";
            }
        } else if ("00".equals(ai)) {
            if (value.matches("\\d{18}")) {
                int expected = mod10CheckDigit(value.substring(0, 17));
                int actual = value.charAt(17) - '0';
                note = expected == actual ? "Cifra di controllo OK" : "Cifra di controllo errata (attesa " + expected + ")";
            } else {
                note = "SSCC non di 18 cifre";
            }
        } else if ("422".equals(ai)) {
            String country = countryName(value);
            if (country != null) display = country + " (" + value + ")";
        }
        r.fields.add(new Field(ai, label, value, display, note));
    }

    /** Cifra di controllo GS1 (modulo 10, pesi 3 e 1 da destra) per GTIN/SSCC senza la cifra finale. */
    public static int mod10CheckDigit(String body) {
        int sum = 0;
        int weight = 3;
        for (int i = body.length() - 1; i >= 0; i--) {
            int d = body.charAt(i) - '0';
            if (d < 0 || d > 9) return -1;
            sum += d * weight;
            weight = weight == 3 ? 1 : 3;
        }
        return (10 - (sum % 10)) % 10;
    }

    /** YYMMDD -> [GG/MM/AAAA, nota]. Giorno 00 = ultimo giorno del mese. */
    static String[] formatDate6(String v) {
        if (v == null || v.length() != 6 || !v.matches("\\d{6}")) return new String[]{v, "Data non valida"};
        int yy = Integer.parseInt(v.substring(0, 2));
        int mm = Integer.parseInt(v.substring(2, 4));
        int dd = Integer.parseInt(v.substring(4, 6));
        int year = 2000 + yy;
        if (mm < 1 || mm > 12) return new String[]{v, "Mese non valido"};
        int maxDay = daysInMonth(year, mm);
        String note = "";
        if (dd == 0) {
            dd = maxDay;
            note = "Giorno 00 = ultimo giorno del mese";
        } else if (dd > maxDay) {
            return new String[]{v, "Giorno non valido"};
        }
        return new String[]{String.format("%02d/%02d/%04d", dd, mm, year), note};
    }

    /** YYMMDDHHMM (AI 7003) -> [GG/MM/AAAA HH:MM, nota]. */
    static String[] formatDate10(String v) {
        if (v == null || v.length() != 10 || !v.matches("\\d{10}")) return new String[]{v, "Data/ora non valida"};
        String[] d = formatDate6(v.substring(0, 6));
        if (d[0].equals(v.substring(0, 6))) return new String[]{v, "Data non valida"};
        int hh = Integer.parseInt(v.substring(6, 8));
        int min = Integer.parseInt(v.substring(8, 10));
        if (hh > 23 || min > 59) return new String[]{d[0], "Ora non valida"};
        String note = d[1];
        return new String[]{d[0] + " " + String.format("%02d:%02d", hh, min), note};
    }

    private static int daysInMonth(int year, int month) {
        switch (month) {
            case 2:
                boolean leap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
                return leap ? 29 : 28;
            case 4:
            case 6:
            case 9:
            case 11:
                return 30;
            default:
                return 31;
        }
    }

    private static String countryName(String code) {
        switch (code) {
            case "036": return "Australia";
            case "040": return "Austria";
            case "056": return "Belgio";
            case "156": return "Cina";
            case "203": return "Repubblica Ceca";
            case "208": return "Danimarca";
            case "246": return "Finlandia";
            case "250": return "Francia";
            case "276": return "Germania";
            case "300": return "Grecia";
            case "348": return "Ungheria";
            case "372": return "Irlanda";
            case "380": return "Italia";
            case "392": return "Giappone";
            case "528": return "Paesi Bassi";
            case "578": return "Norvegia";
            case "616": return "Polonia";
            case "620": return "Portogallo";
            case "703": return "Slovacchia";
            case "705": return "Slovenia";
            case "724": return "Spagna";
            case "752": return "Svezia";
            case "756": return "Svizzera";
            case "826": return "Regno Unito";
            case "840": return "Stati Uniti";
            default: return null;
        }
    }
}
