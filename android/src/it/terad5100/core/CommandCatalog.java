package it.terad5100.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Catalogo dei codici di configurazione Tera D5100 (manuale TR-UM017-IT-ZQ Ver.02.1.04).
 * FILE GENERATO da tools/gen_catalog.py a partire da commands/tera-d5100-commands.json: non modificare a mano.
 */
public final class CommandCatalog {
    public static final class Entry {
        public final String code;
        public final String group;
        public final String label;
        public final String action;
        public final String field;
        public final String value;
        public final boolean isDefault;

        Entry(String code, String group, String label, String action, String field, String value, boolean isDefault) {
            this.code = code;
            this.group = group;
            this.label = label;
            this.action = action;
            this.field = field == null ? "" : field;
            this.value = value == null ? "" : value;
            this.isDefault = isDefault;
        }
    }

    private static final Entry[] ALL = {
        new Entry("%%SpecCode93", "Sistema", "Predefinito di fabbrica", "factory_default", "", "", false),
        new Entry("%%SpecCode39", "Sistema", "Mostra la versione del firmware", "firmware", "", "", false),
        new Entry("%%SpecCode99", "Sistema", "Accoppiamento del ricevitore", "pairing", "", "", false),
        new Entry("%%SpecCode10", "Modalità e memoria", "Modalità in tempo reale", "set", "mode", "realtime", true),
        new Entry("%%SpecCode11", "Modalità e memoria", "Modalità di memorizzazione", "set", "mode", "storage", false),
        new Entry("%%SpecCode16", "Modalità e memoria", "Carica tutti i codici", "upload_all", "", "", false),
        new Entry("%%SpecCode17", "Modalità e memoria", "Record totali", "query_records", "", "", false),
        new Entry("%%SpecCode18", "Modalità e memoria", "Cancella tutti i codici", "clear_memory", "", "", false),
        new Entry("%%SpecCode15", "Modalità e memoria", "Livello della batteria", "query_battery", "", "", false),
        new Entry("%%SpecCodeA8", "Interfaccia", "2.4G Connessione wireless", "set", "iface", "2.4g", true),
        new Entry("%%SpecCodeAE", "Interfaccia", "Connessione COM virtuale (USB-COM)", "set", "iface", "usb-com", false),
        new Entry("%%SpecCode77", "Feedback", "Vibrazione On", "set", "vibration", "true", false),
        new Entry("%%SpecCode76", "Feedback", "Vibrazione Off", "set", "vibration", "false", true),
        new Entry("%%SpecCode40", "Layout tastiera", "Layout: Stati Uniti", "set", "layout", "US", true),
        new Entry("%%SpecCode42", "Layout tastiera", "Layout: Francia", "set", "layout", "FR", false),
        new Entry("%%SpecCode41", "Layout tastiera", "Layout: Germania", "set", "layout", "DE", false),
        new Entry("%%SpecCode43", "Layout tastiera", "Layout: Spagna", "set", "layout", "ES", false),
        new Entry("%%SpecCode45", "Layout tastiera", "Layout: Giappone", "set", "layout", "JP", false),
        new Entry("%%SpecCode44", "Layout tastiera", "Layout: Italia", "set", "layout", "IT", false),
        new Entry("%%SpecCode47", "Layout tastiera", "Layout: Belgio (Francese)", "set", "layout", "BE-FR", false),
        new Entry("%%SpecCode5D", "Layout tastiera", "Layout: Slovacchia", "set", "layout", "SK", false),
        new Entry("%%SpecCode49", "Layout tastiera", "Layout: Regno Unito", "set", "layout", "UK", false),
        new Entry("%%SpecCode48", "Layout tastiera", "Layout: Portogallo", "set", "layout", "PT", false),
        new Entry("%%SpecCode4A", "Layout tastiera", "Layout: Brasile (Portoghese)", "set", "layout", "BR-PT", false),
        new Entry("%%SpecCode4B", "Layout tastiera", "Layout: Germania (iOS)", "set", "layout", "DE-IOS", false),
        new Entry("%%SpecCode4D", "Layout tastiera", "Layout: Repubblica ceca", "set", "layout", "CZ", false),
        new Entry("%%SpecCode4C", "Layout tastiera", "Layout: Russia", "set", "layout", "RU", false),
        new Entry("%%SpecCode4F", "Layout tastiera", "Layout: Turchia Q", "set", "layout", "TR-Q", false),
        new Entry("%%SpecCode4E", "Layout tastiera", "Layout: Italia 142", "set", "layout", "IT-142", false),
        new Entry("%%SpecCode51", "Layout tastiera", "Layout: Svezia/Finlandia", "set", "layout", "SE-FI", false),
        new Entry("%%SpecCode50", "Layout tastiera", "Layout: Turchia F", "set", "layout", "TR-F", false),
        new Entry("%%SpecCode53", "Layout tastiera", "Layout: Danimarca", "set", "layout", "DK", false),
        new Entry("%%SpecCode52", "Layout tastiera", "Layout: Messico (Spagnolo)", "set", "layout", "MX-ES", false),
        new Entry("%%SpecCode55", "Layout tastiera", "Layout: Croazia", "set", "layout", "HR", false),
        new Entry("%%SpecCode54", "Layout tastiera", "Layout: Norvegia", "set", "layout", "NO", false),
        new Entry("%%SpecCode57", "Layout tastiera", "Layout: Svizzera (Francese)", "set", "layout", "CH-FR", false),
        new Entry("%%SpecCode56", "Layout tastiera", "Layout: Svizzera (Tedesca)", "set", "layout", "CH-DE", false),
        new Entry("%%SpecCode59", "Layout tastiera", "Layout: Ungheria", "set", "layout", "HU", false),
        new Entry("%%SpecCode58", "Layout tastiera", "Layout: Olandese (Paesi Bassi)", "set", "layout", "NL", false),
        new Entry("%%SpecCode5B", "Layout tastiera", "Layout: Canada (Francese)", "set", "layout", "CA-FR", false),
        new Entry("%%SpecCode5A", "Layout tastiera", "Layout: Polonia", "set", "layout", "PL", false),
        new Entry("%%SpecCode5C", "Layout tastiera", "Layout: America Latina", "set", "layout", "LATAM", false),
        new Entry("%%SpecCode46", "Layout tastiera", "Layout: Internazionale", "set", "layout", "INT", false),
        new Entry("%%SpecCode94", "Cicalino e sonno", "Volume del cicalino: Off", "set", "buzzer", "off", false),
        new Entry("%%SpecCode95", "Cicalino e sonno", "Volume del cicalino: Basso", "set", "buzzer", "low", false),
        new Entry("%%SpecCode96", "Cicalino e sonno", "Volume del cicalino: Medio", "set", "buzzer", "medium", false),
        new Entry("%%SpecCode97", "Cicalino e sonno", "Volume del cicalino: Alto", "set", "buzzer", "high", true),
        new Entry("%%SpecCode30", "Cicalino e sonno", "Timer sonno: 30 secondi", "set", "sleep", "30s", true),
        new Entry("%%SpecCode31", "Cicalino e sonno", "Timer sonno: 1 minuto", "set", "sleep", "1m", false),
        new Entry("%%SpecCode32", "Cicalino e sonno", "Timer sonno: 2 minuti", "set", "sleep", "2m", false),
        new Entry("%%SpecCode33", "Cicalino e sonno", "Timer sonno: 5 minuti", "set", "sleep", "5m", false),
        new Entry("%%SpecCode34", "Cicalino e sonno", "Timer sonno: 10 minuti", "set", "sleep", "10m", false),
        new Entry("%%SpecCode35", "Cicalino e sonno", "Timer sonno: 30 minuti", "set", "sleep", "30m", false),
        new Entry("%%SpecCode38", "Cicalino e sonno", "Timer sonno: Immediatamente", "set", "sleep", "immediate", false),
        new Entry("%%SpecCode36", "Cicalino e sonno", "Timer sonno: Mai", "set", "sleep", "never", false),
        new Entry("%%SpecCodeA5", "Conversione e GS", "Conversione tastiera: Off", "set", "conversion", "off", true),
        new Entry("%%SpecCodeA6", "Conversione e GS", "Conversione tastiera: Inverti maiuscole/minuscole", "set", "conversion", "invert", false),
        new Entry("%%SpecCodeA4", "Conversione e GS", "Conversione tastiera: Tutto maiuscolo", "set", "conversion", "upper", false),
        new Entry("%%SpecCodeA3", "Conversione e GS", "Conversione tastiera: Tutto minuscolo", "set", "conversion", "lower", false),
        new Entry("%%SpecCodeEF", "Conversione e GS", "Sostituzione GS: On", "set", "gs", "true", false),
        new Entry("%%SpecCodeEE", "Conversione e GS", "Sostituzione GS: Off", "set", "gs", "false", true),
        new Entry("A8E7A1", "Lettura e Codice ID", "Codice ID: On", "set", "codeId", "true", false),
        new Entry("A8E7A0", "Lettura e Codice ID", "Codice ID: Off", "set", "codeId", "false", true),
        new Entry("A86761", "Lettura e Codice ID", "Specchio QR Code: On", "set", "mirror.qr", "true", false),
        new Entry("A86760", "Lettura e Codice ID", "Specchio QR Code: Off", "set", "mirror.qr", "false", true),
        new Entry("A7F7D1", "Lettura e Codice ID", "Specchio Data Matrix: On", "set", "mirror.dm", "true", false),
        new Entry("A7F7D0", "Lettura e Codice ID", "Specchio Data Matrix: Off", "set", "mirror.dm", "false", true),
        new Entry("A6D871", "Lettura e Codice ID", "Specchio tutte le simbologie: On", "set", "mirror.all", "true", false),
        new Entry("A6D870", "Lettura e Codice ID", "Specchio tutte le simbologie: Off", "set", "mirror.all", "false", true),
        new Entry("VIDREV0", "Lettura e Codice ID", "Video all'indietro: Solo regolare", "set", "video", "regular", true),
        new Entry("VIDREV2", "Lettura e Codice ID", "Video all'indietro: Sia regolare che inverso", "set", "video", "both", false),
        new Entry("FFFEFD", "Simbologie", "Tutte le simbologie: On", "all_sym", "", "all:true", false),
        new Entry("FFFEFC", "Simbologie", "Tutte le simbologie: Off", "all_sym", "", "all:false", false),
        new Entry("FFFEFB", "Simbologie", "Tutte le simbologie 1D: On", "all_sym", "", "1d:true", false),
        new Entry("FFFEFA", "Simbologie", "Tutte le simbologie 1D: Off", "all_sym", "", "1d:false", false),
        new Entry("FFFEF9", "Simbologie", "Tutte le simbologie 2D: On", "all_sym", "", "2d:true", false),
        new Entry("FFFEF8", "Simbologie", "Tutte le simbologie 2D: Off", "all_sym", "", "2d:false", false),
        new Entry("6667A1", "Simbologie", "Linea aerea 2 di 5: On", "set", "sym.airline2of5", "true", false),
        new Entry("6667A0", "Simbologie", "Linea aerea 2 di 5: Off", "set", "sym.airline2of5", "false", true),
        new Entry("66C761", "Simbologie", "Codice Azteco: On", "set", "sym.aztec", "true", false),
        new Entry("66C760", "Simbologie", "Codice Azteco: Off", "set", "sym.aztec", "false", true),
        new Entry("6677A1", "Simbologie", "Codabar: On", "set", "sym.codabar", "true", true),
        new Entry("6677A0", "Simbologie", "Codabar: Off", "set", "sym.codabar", "false", false),
        new Entry("667791", "Simbologie", "Codice 128: On", "set", "sym.code128", "true", true),
        new Entry("667790", "Simbologie", "Codice 128: Off", "set", "sym.code128", "false", false),
        new Entry("666791", "Simbologie", "Codice 11: On", "set", "sym.code11", "true", false),
        new Entry("666790", "Simbologie", "Codice 11: Off", "set", "sym.code11", "false", true),
        new Entry("667771", "Simbologie", "Codice 39: On", "set", "sym.code39", "true", true),
        new Entry("667770", "Simbologie", "Codice 39: Off", "set", "sym.code39", "false", false),
        new Entry("6687B1", "Simbologie", "Codice 32: On", "set", "sym.code32", "true", false),
        new Entry("6687B0", "Simbologie", "Codice 32: Off", "set", "sym.code32", "false", true),
        new Entry("667781", "Simbologie", "Codice 93: On", "set", "sym.code93", "true", false),
        new Entry("667780", "Simbologie", "Codice 93: Off", "set", "sym.code93", "false", true),
        new Entry("A66761", "Simbologie", "Composito: On", "set", "sym.composite", "true", false),
        new Entry("A66760", "Simbologie", "Composito: Off", "set", "sym.composite", "false", true),
        new Entry("66B791", "Simbologie", "Data Matrix: On", "set", "sym.datamatrix", "true", false),
        new Entry("66B790", "Simbologie", "Data Matrix: Off", "set", "sym.datamatrix", "false", true),
        new Entry("6677C1", "Simbologie", "EAN/UPC: On", "set", "sym.ean_upc", "true", true),
        new Entry("6677C0", "Simbologie", "EAN/UPC: Off", "set", "sym.ean_upc", "false", false),
        new Entry("6687A1", "Simbologie", "EAN-8: On", "set", "sym.ean8", "true", true),
        new Entry("6687A0", "Simbologie", "EAN-8: Off", "set", "sym.ean8", "false", false),
        new Entry("668771", "Simbologie", "EAN-13: On", "set", "sym.ean13", "true", true),
        new Entry("668770", "Simbologie", "EAN-13: Off", "set", "sym.ean13", "false", false),
        new Entry("6687C1", "Simbologie", "UPC-A: On", "set", "sym.upca", "true", true),
        new Entry("6687C0", "Simbologie", "UPC-A: Off", "set", "sym.upca", "false", false),
        new Entry("668761", "Simbologie", "UPC-E: On", "set", "sym.upce", "true", true),
        new Entry("668760", "Simbologie", "UPC-E: Off", "set", "sym.upce", "false", false),
        new Entry("66A791", "Simbologie", "GS1 DataBar Omnidirezionale (RSS-14): On", "set", "sym.databar_omni", "true", false),
        new Entry("66A790", "Simbologie", "GS1 DataBar Omnidirezionale (RSS-14): Off", "set", "sym.databar_omni", "false", true),
        new Entry("66A7B1", "Simbologie", "GS1 DataBar Espanso (RSS Expanded): On", "set", "sym.databar_expanded", "true", false),
        new Entry("66A7B0", "Simbologie", "GS1 DataBar Espanso (RSS Expanded): Off", "set", "sym.databar_expanded", "false", true),
        new Entry("66A7A1", "Simbologie", "GS1 DataBar Limitato (RSS Limited): On", "set", "sym.databar_limited", "true", false),
        new Entry("66A7A0", "Simbologie", "GS1 DataBar Limitato (RSS Limited): Off", "set", "sym.databar_limited", "false", true),
        new Entry("8D9771", "Simbologie", "Han Xin Codice: On", "set", "sym.hanxin", "true", false),
        new Entry("8D9770", "Simbologie", "Han Xin Codice: Off", "set", "sym.hanxin", "false", true),
        new Entry("6697C1", "Simbologie", "Hong Kong 2 di 5 (China Post): On", "set", "sym.hongkong2of5", "true", false),
        new Entry("6697C0", "Simbologie", "Hong Kong 2 di 5 (China Post): Off", "set", "sym.hongkong2of5", "false", true),
        new Entry("6677B1", "Simbologie", "Interlacciato 2 di 5 (ITF): On", "set", "sym.itf", "true", false),
        new Entry("6677B0", "Simbologie", "Interlacciato 2 di 5 (ITF): Off", "set", "sym.itf", "false", true),
        new Entry("6667B1", "Simbologie", "Matrice 2 di 5: On", "set", "sym.matrix2of5", "true", false),
        new Entry("6667B0", "Simbologie", "Matrice 2 di 5: Off", "set", "sym.matrix2of5", "false", true),
        new Entry("66C7A1", "Simbologie", "Matrice Codice (MaxiCode): On", "set", "sym.maxicode", "true", false),
        new Entry("66C7A0", "Simbologie", "Matrice Codice (MaxiCode): Off", "set", "sym.maxicode", "false", true),
        new Entry("66A7D1", "Simbologie", "Micro PDF417: On", "set", "sym.micropdf417", "true", false),
        new Entry("66A7D0", "Simbologie", "Micro PDF417: Off", "set", "sym.micropdf417", "false", true),
        new Entry("66C7B1", "Simbologie", "Micro Codice QR: On", "set", "sym.microqr", "true", false),
        new Entry("66C7B0", "Simbologie", "Micro Codice QR: Off", "set", "sym.microqr", "false", true),
        new Entry("668781", "Simbologie", "MSI: On", "set", "sym.msi", "true", false),
        new Entry("668780", "Simbologie", "MSI: Off", "set", "sym.msi", "false", true),
        new Entry("666761", "Simbologie", "PDF417: On", "set", "sym.pdf417", "true", true),
        new Entry("666760", "Simbologie", "PDF417: Off", "set", "sym.pdf417", "false", false),
        new Entry("ACF7B1", "Simbologie", "Pharmacode: On", "set", "sym.pharmacode", "true", false),
        new Entry("ACF7B0", "Simbologie", "Pharmacode: Off", "set", "sym.pharmacode", "false", true),
        new Entry("66C781", "Simbologie", "QR Code: On", "set", "sym.qr", "true", true),
        new Entry("66C780", "Simbologie", "QR Code: Off", "set", "sym.qr", "false", false),
        new Entry("A6E760", "Simbologie", "Indirizzo Web (QR): On", "set", "sym.qr_web", "true", true),
        new Entry("A6E761", "Simbologie", "Indirizzo Web (QR): Off", "set", "sym.qr_web", "false", false),
        new Entry("667761", "Simbologie", "Dritto 2 di 5 Industriale: On", "set", "sym.straight2of5", "true", false),
        new Entry("667760", "Simbologie", "Dritto 2 di 5 Industriale: Off", "set", "sym.straight2of5", "false", true),
        new Entry("6667D1", "Simbologie", "Telepen: On", "set", "sym.telepen", "true", false),
        new Entry("6667D0", "Simbologie", "Telepen: Off", "set", "sym.telepen", "false", true),
        new Entry("AF8771", "Simbologie", "Telepen: Abilitazione Digitale Telepen", "set", "opt.telepenDigital", "true", false),
        new Entry("AF8770", "Simbologie", "Telepen: Chiude Digital Telepen", "set", "opt.telepenDigital", "false", true),
        new Entry("9EF882", "Opzioni simbologia", "Codabar: Nessun carattere di controllo (cifra di controllo)", "set", "opt.codabarControl", "none", true),
        new Entry("9EF880", "Opzioni simbologia", "Codabar: Valida e trasmetti cifra di controllo", "set", "opt.codabarControl", "validate_transmit", false),
        new Entry("9EF881", "Opzioni simbologia", "Codabar: Valida, ma non trasmettere la cifra di controllo", "set", "opt.codabarControl", "validate_no_transmit", false),
        new Entry("6DD7D1", "Opzioni simbologia", "Codabar: Trasmetti caratteri start/stop", "set", "opt.codabarStartStop", "true", false),
        new Entry("6DD7D0", "Opzioni simbologia", "Codabar: Non trasmettere caratteri start/stop", "set", "opt.codabarStartStop", "false", true),
        new Entry("6E67B0", "Opzioni simbologia", "Codice 11: 1 cifra di controllo", "set", "opt.code11CheckDigits", "1", true),
        new Entry("6E67B1", "Opzioni simbologia", "Codice 11: 2 cifre di controllo", "set", "opt.code11CheckDigits", "2", false),
        new Entry("6DD791", "Opzioni simbologia", "Codice 11: Trasmetti cifra di controllo", "set", "opt.code11TransmitCheck", "true", false),
        new Entry("6DD790", "Opzioni simbologia", "Codice 11: Non trasmettere cifra di controllo", "set", "opt.code11TransmitCheck", "false", true),
        new Entry("9F6862", "Opzioni simbologia", "Codice 39: Valida, ma non trasmettere", "set", "opt.code39Control", "validate_no_transmit", false),
        new Entry("9F6860", "Opzioni simbologia", "Codice 39: Nessun carattere di controllo", "set", "opt.code39Control", "none", true),
        new Entry("9F6861", "Opzioni simbologia", "Codice 39: Valida e trasmetti", "set", "opt.code39Control", "validate_transmit", false),
        new Entry("6687D1", "Opzioni simbologia", "Codice 39: ASCII completo On", "set", "opt.code39FullAscii", "true", false),
        new Entry("6687D0", "Opzioni simbologia", "Codice 39: ASCII completo Off", "set", "opt.code39FullAscii", "false", true),
        new Entry("6DF761", "Opzioni simbologia", "EAN-8: Trasmetti cifra di controllo", "set", "opt.ean8TransmitCheck", "true", true),
        new Entry("6DF760", "Opzioni simbologia", "EAN-8: Non trasmettere la cifra di controllo", "set", "opt.ean8TransmitCheck", "false", false),
        new Entry("6DB781", "Opzioni simbologia", "EAN-8 convertito in EAN-13: On", "set", "opt.ean8ToEan13", "true", false),
        new Entry("6DB780", "Opzioni simbologia", "EAN-8 convertito in EAN-13: Off", "set", "opt.ean8ToEan13", "false", true),
        new Entry("6DF781", "Opzioni simbologia", "EAN-13: Trasmetti cifra di controllo", "set", "opt.ean13TransmitCheck", "true", true),
        new Entry("6DF780", "Opzioni simbologia", "EAN-13: Non trasmettere la cifra di controllo", "set", "opt.ean13TransmitCheck", "false", false),
        new Entry("6DB7D1", "Opzioni simbologia", "UPC-A: Trasmetti cifra di controllo", "set", "opt.upcaTransmitCheck", "true", true),
        new Entry("6DB7D0", "Opzioni simbologia", "UPC-A: Non trasmettere la cifra di controllo", "set", "opt.upcaTransmitCheck", "false", false),
        new Entry("6DB771", "Opzioni simbologia", "UPC-A: Trasmetti cifra di sistema", "set", "opt.upcaSystemDigit", "true", true),
        new Entry("6DB770", "Opzioni simbologia", "UPC-A: Non trasmettere la cifra di sistema", "set", "opt.upcaSystemDigit", "false", false),
        new Entry("6DB7A1", "Opzioni simbologia", "UPC-A convertito in EAN-13: On", "set", "opt.upcaToEan13", "true", false),
        new Entry("6DB7A0", "Opzioni simbologia", "UPC-A convertito in EAN-13: Off", "set", "opt.upcaToEan13", "false", true),
        new Entry("6DB7C0", "Opzioni simbologia", "UPC-E: Non trasmettere la cifra di controllo", "set", "opt.upceTransmitCheck", "false", true),
        new Entry("6DB7C1", "Opzioni simbologia", "UPC-E: Trasmetti la cifra di controllo", "set", "opt.upceTransmitCheck", "true", false),
        new Entry("6DB790", "Opzioni simbologia", "UPC-E: Non trasmettere la cifra di sistema", "set", "opt.upceSystemDigit", "false", true),
        new Entry("6DB791", "Opzioni simbologia", "UPC-E: Trasmetti la cifra di sistema", "set", "opt.upceSystemDigit", "true", false),
        new Entry("6DB7B1", "Opzioni simbologia", "UPC-E convertito in UPC-A: On", "set", "opt.upceToUpca", "true", false),
        new Entry("6DB7B0", "Opzioni simbologia", "UPC-E convertito in UPC-A: Off", "set", "opt.upceToUpca", "false", true),
        new Entry("6787D1", "Opzioni simbologia", "Addenda 2 cifre: On", "set", "opt.addon2", "true", false),
        new Entry("6787D0", "Opzioni simbologia", "Addenda 2 cifre: Off", "set", "opt.addon2", "false", true),
        new Entry("6787C1", "Opzioni simbologia", "Addenda 5 cifre: On", "set", "opt.addon5", "true", false),
        new Entry("6787C0", "Opzioni simbologia", "Addenda 5 cifre: Off", "set", "opt.addon5", "false", true),
        new Entry("678791", "Opzioni simbologia", "Addenda richiesto", "set", "opt.addonRequired", "true", false),
        new Entry("678790", "Opzioni simbologia", "Addenda non richiesto", "set", "opt.addonRequired", "false", true),
        new Entry("A87781", "Opzioni simbologia", "Nessuno spazio prima del codice addenda", "set", "opt.addonSpace", "false", true),
        new Entry("A87780", "Opzioni simbologia", "Spazio prima del codice addenda", "set", "opt.addonSpace", "true", false),
        new Entry("%%SpecCode9D", "Terminatori", "Terminatore: LF (Line Feed)", "set", "terminator", "lf", false),
        new Entry("%%SpecCode9C", "Terminatori", "Terminatore: CR (Carriage Return)", "set", "terminator", "cr", false),
        new Entry("%%SpecCodeA2", "Terminatori", "Terminatore: TAB (HT)", "set", "terminator", "tab", false),
        new Entry("%%SpecCode9E", "Terminatori", "Terminatore: LF & CR", "set", "terminator", "lfcr", true),
        new Entry("%%SpecCode9F", "Terminatori", "Terminatore: Nessuno", "set", "terminator", "none", false),
        new Entry("%%SpecCode9A", "Prefisso e suffisso", "Add Prefix", "prefix", "", "", false),
        new Entry("%%SpecCode9B", "Prefisso e suffisso", "Add Suffix", "suffix", "", "", false),
        new Entry("%%SpecCodeA0", "Caratteri nascosti", "Nascondi i primi caratteri", "hide_first", "", "", false),
        new Entry("%%SpecCodeA1", "Caratteri nascosti", "Nascondi gli ultimi caratteri", "hide_last", "", "", false),
        new Entry("%%SpecCode1B", "Timestamp", "Timestamp: Mostra ora corrente (prima del codice)", "set", "timestamp", "prefix", false),
        new Entry("%%SpecCodeC0", "Timestamp", "Timestamp: Off", "set", "timestamp", "off", true),
        new Entry("%%SpecCodeC1", "Timestamp", "Timestamp: prefisso prima dei codici a barre", "set", "timestamp", "prefix", false),
        new Entry("%%SpecCodeC2", "Timestamp", "Timestamp: prefisso dopo i codici a barre", "set", "timestamp", "after", false),
        new Entry("%%SpecCodeBA0000", "Escape", "Set di caratteri di escape 0", "set", "escapeSet", "0", true),
        new Entry("%%SpecCodeBA0001", "Escape", "Set di caratteri di escape 1", "set", "escapeSet", "1", false),
        new Entry("%%SpecCodeBA0002", "Escape", "Set di caratteri di escape 2", "set", "escapeSet", "2", false),
        new Entry("%%SpecCodeBA0003", "Escape", "Set di caratteri di escape 3", "set", "escapeSet", "3", false),
        new Entry("%%SpecCodeBA0004", "Escape", "Set di caratteri di escape 4", "set", "escapeSet", "4", false),
        new Entry("TRIGPRE", "Scansione e sensore", "Modalità di scansione: Attivata dal sensore", "set", "trigger", "sensor", false),
        new Entry("TRIGMAN", "Scansione e sensore", "Modalità di scansione: Innesco manuale", "set", "trigger", "manual", true),
        new Entry("B67A61", "Scansione e sensore", "Sensibilità (modalità sensore): Ultra-alto", "set", "sensitivity", "ultra", false),
        new Entry("B67A65", "Scansione e sensore", "Sensibilità (modalità sensore): Alto", "set", "sensitivity", "high", false),
        new Entry("B67A610", "Scansione e sensore", "Sensibilità (modalità sensore): Medio", "set", "sensitivity", "medium", true),
        new Entry("B67A615", "Scansione e sensore", "Sensibilità (modalità sensore): Basso", "set", "sensitivity", "low", false),
        new Entry("7EFD64", "Scansione e sensore", "Intervallo di lettura: 200 ms", "set", "readInterval", "200", false),
        new Entry("7EFD67", "Scansione e sensore", "Intervallo di lettura: 350 ms", "set", "readInterval", "350", false),
        new Entry("7EFD610", "Scansione e sensore", "Intervallo di lettura: 500 ms", "set", "readInterval", "500", true),
        new Entry("7EFD620", "Scansione e sensore", "Intervallo di lettura: 1000 ms", "set", "readInterval", "1000", false),
        new Entry("7EFD640", "Scansione e sensore", "Intervallo di lettura: 2000 ms", "set", "readInterval", "2000", false),
        new Entry("7EFD660", "Scansione e sensore", "Intervallo di lettura: 3000 ms", "set", "readInterval", "3000", false),
        new Entry("B66771", "Luci e Aimer", "Aimer On", "set", "aimer", "true", true),
        new Entry("B66770", "Luci e Aimer", "Aimer Off", "set", "aimer", "false", false),
        new Entry("B66781", "Luci e Aimer", "Luci Accese", "set", "lights", "true", true),
        new Entry("B66780", "Luci e Aimer", "Luci Spente", "set", "lights", "false", false),
    };

    private static final Map<String, Entry> BY_CODE = new HashMap<String, Entry>();

    static {
        for (Entry e : ALL) {
            String key = e.code.trim().toUpperCase(Locale.ROOT);
            if (BY_CODE.put(key, e) != null) throw new IllegalStateException("Codice duplicato nel catalogo: " + key);
        }
    }

    private CommandCatalog() {}

    public static Entry find(String code) {
        if (code == null) return null;
        return BY_CODE.get(code.trim().toUpperCase(Locale.ROOT));
    }

    public static Entry[] all() {
        return ALL.clone();
    }
}
