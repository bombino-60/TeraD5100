import it.terad5100.core.CommandCatalog;
import it.terad5100.core.Settings;
import it.terad5100.core.TeraEngine;
import it.terad5100.core.TeraEngine.Input;
import it.terad5100.core.TeraEngine.Outcome;

import java.util.ArrayList;
import java.util.List;

/**
 * Test JVM del motore TeraEngine (nessuna dipendenza Android).
 * Uso: java -cp build/classes EngineTest  (vedi tests/run-tests.mjs)
 */
public final class EngineTest {
    private static int passed = 0;
    private static final List<String> failures = new ArrayList<String>();
    private static long clock = 1_800_000_000_000L;

    private static void check(String name, boolean cond, String detail) {
        if (cond) {
            passed++;
        } else {
            failures.add(name + (detail == null || detail.isEmpty() ? "" : " — " + detail));
        }
    }

    private static void eq(String name, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        check(name, ok, "atteso <" + expected + "> ottenuto <" + actual + ">");
    }

    private static Input in(TeraEngine eng, String text, String fmt) {
        clock += 1000;
        return new Input(text, fmt, clock);
    }

    private static Outcome scan(TeraEngine eng, String text, String fmt) {
        return eng.process(in(eng, text, fmt));
    }

    private static void engComplete(TeraEngine eng, Outcome o) {
        eng.complete(o, true);
    }

    public static void main(String[] args) {
        testCatalog();
        testDefaults();
        testRealtime();
        testStorage();
        testQuantityNonGs1();
        testDescriptionFromCode();
        testLotExpiryMeta();
        testPrefixSuffix();
        testHide();
        testConversionAndTerminators();
        testCodeIdAndGs();
        testEanUpc();
        testSymbologies();
        testEscapeSets();
        testMisc();
        testInterface();
        testPersistence();

        System.out.println("Test superati: " + passed + ", falliti: " + failures.size());
        for (String f : failures) System.out.println("  FAIL: " + f);
        if (!failures.isEmpty()) System.exit(1);
    }

    private static void testCatalog() {
        CommandCatalog.Entry[] all = CommandCatalog.all();
        check("catalogo: almeno 200 comandi", all.length >= 200, "n=" + all.length);
        int dups = 0;
        for (CommandCatalog.Entry e : all) if (CommandCatalog.find(e.code) != e) dups++;
        eq("catalogo: lookup per codice", 0, dups);
        eq("catalogo: lookup case-insensitive", "%%SpecCode10", CommandCatalog.find("%%speccode10").code);
        eq("catalogo: 40 = layout US", "US", CommandCatalog.find("%%SpecCode40").value);
        eq("catalogo: 44 = layout IT", "IT", CommandCatalog.find("%%SpecCode44").value);
        eq("catalogo: 66A791 = DataBar Omni", "sym.databar_omni", CommandCatalog.find("66A791").field);
        eq("catalogo: 8D9771 = Han Xin", "sym.hanxin", CommandCatalog.find("8D9771").field);
        eq("catalogo: 6697C1 = Hong Kong", "sym.hongkong2of5", CommandCatalog.find("6697C1").field);
        eq("catalogo: 6677B1 = ITF", "sym.itf", CommandCatalog.find("6677B1").field);
        eq("catalogo: 6667B1 = Matrice 2 di 5", "sym.matrix2of5", CommandCatalog.find("6667B1").field);
        eq("catalogo: 66C7A1 = MaxiCode", "sym.maxicode", CommandCatalog.find("66C7A1").field);
        eq("catalogo: 668781 = MSI", "sym.msi", CommandCatalog.find("668781").field);
        eq("catalogo: 666761 = PDF417", "sym.pdf417", CommandCatalog.find("666761").field);
        eq("catalogo: ACF7B1 = Pharmacode", "sym.pharmacode", CommandCatalog.find("ACF7B1").field);
        eq("catalogo: 66C781 = QR", "sym.qr", CommandCatalog.find("66C781").field);
        eq("catalogo: A6E760 = Indirizzo Web", "sym.qr_web", CommandCatalog.find("A6E760").field);
        eq("catalogo: 6DF781 = EAN-13 check", "opt.ean13TransmitCheck", CommandCatalog.find("6DF781").field);
        eq("catalogo: 9A = Add Prefix", "prefix", CommandCatalog.find("%%SpecCode9A").action);
        eq("catalogo: 9B = Add Suffix", "suffix", CommandCatalog.find("%%SpecCode9B").action);
        eq("catalogo: A0 = nascondi primi", "hide_first", CommandCatalog.find("%%SpecCodeA0").action);
        eq("catalogo: A1 = nascondi ultimi", "hide_last", CommandCatalog.find("%%SpecCodeA1").action);
    }

    private static void testDefaults() {
        TeraEngine eng = new TeraEngine();
        Settings s = eng.settings;
        eq("default: mode", "realtime", s.mode);
        eq("default: terminator", "lfcr", s.terminator);
        eq("default: layout", "US", s.layout);
        eq("default: buzzer", "high", s.buzzer);
        eq("default: escapeSet", 0, s.escapeSet);
        eq("default: prefix", "", s.prefix);
        eq("default: code128", true, s.sym("code128"));
        eq("default: qr", true, s.sym("qr"));
        eq("default: datamatrix on (emulatore: UDI dispositivi medici)", true, s.sym("datamatrix"));
        eq("default: itf off", false, s.sym("itf"));
        eq("default: pdf417 on", true, s.sym("pdf417"));
        eq("default: codeId off", false, s.codeId);
        eq("default: battery", 100, eng.battery);
        eq("default: wire EAN13 senza opzioni", "8001234567890\r\n", eng.formatWire("8001234567890", "EAN_13", clock));
        eq("default: wire Code128", "ABC-123\r\n", eng.formatWire("ABC-123", "CODE_128", clock));
        eq("escape visibile", "ABC\\r\\n\\x1D", TeraEngine.escapeVisible("ABC\r\n\u001d"));
        eq("hex", "41 42 0D 0A", TeraEngine.hexBytes("AB\r\n"));
    }

    private static void testRealtime() {
        TeraEngine eng = new TeraEngine();
        Outcome o = scan(eng, "ABC-123", "CODE_128");
        eq("realtime: kind", "data", o.kind);
        eq("realtime: in attesa di ack", true, o.awaitingAck);
        eq("realtime: wire", "ABC-123\r\n", o.wire);
        eng.complete(o, true);
        eq("realtime: consegnato", TeraEngine.ST_DELIVERED, o.status);
        eq("realtime: beep ok", "ok", o.beep);
        eq("realtime: 1 lampeggio", 1, o.ledFlashes);

        Outcome o2 = scan(eng, "XYZ", "CODE_128");
        eng.complete(o2, false);
        eq("realtime: fallito", TeraEngine.ST_FAILED, o2.status);
        eq("realtime: 3 bip bassi", "error", o2.beep);
        eq("realtime: 3 lampeggi", 3, o2.ledFlashes);
        eq("realtime: nessuna memoria", 0, eng.memory.size());

        Outcome q = scan(eng, "%%SpecCode39", "CODE_128");
        eq("firmware: in attesa", true, q.awaitingAck);
        eq("firmware: risposta", "Tera D5100 Ver.02.1.04\r\n", q.wire);
        eq("firmware: etichetta", "Mostra la versione del firmware", q.commandLabel);
        eng.complete(q, true);
        eq("firmware: consegnato", TeraEngine.ST_DELIVERED, q.status);

        Outcome b = scan(eng, "%%SpecCode15", "CODE_128");
        eq("batteria: risposta", "Livello batteria: 100%\r\n", b.wire);
    }

    private static void testStorage() {
        TeraEngine eng = new TeraEngine();
        Outcome m = scan(eng, "%%SpecCode11", "CODE_128");
        eq("storage: modo", "storage", eng.settings.mode);
        eq("storage: esito config", TeraEngine.ST_CONFIG, m.status);
        eq("storage: beep config", "config", m.beep);

        Outcome s1 = scan(eng, "CODE-1", "CODE_128");
        eq("storage: memorizzato", TeraEngine.ST_STORED, s1.status);
        eq("storage: stored flag", true, s1.stored);
        eq("storage: beep stored", "stored", s1.beep);
        eq("storage: anteprima wire", "CODE-1\r\n", s1.wire);
        eq("storage: 1 record", 1, eng.memory.size());
        Outcome s2 = scan(eng, "CODE-2", "CODE_128");
        eq("storage: 2 record", 2, s2.records);
        eq("storage: non in attesa di ack", false, s2.awaitingAck);

        Outcome rt = scan(eng, "%%SpecCode17", "CODE_128");
        eq("record totali: wire", "Record totali: 2\r\n", rt.wire);
        eq("record totali: in attesa", true, rt.awaitingAck);
        eng.complete(rt, true);

        Outcome up = scan(eng, "%%SpecCode16", "CODE_128");
        eq("carica tutti: in attesa", true, up.awaitingAck);
        eq("carica tutti: 2 elementi", 2, up.items.size());
        eq("carica tutti: wire 1", "CODE-1\r\n", up.items.get(0).wire);
        eq("carica tutti: wire 2", "CODE-2\r\n", up.items.get(1).wire);
        eng.complete(up, false);
        eq("carica tutti fallito: memoria intatta", 2, eng.memory.size());
        eq("carica tutti fallito: 3 lampeggi", 3, up.ledFlashes);

        Outcome up2 = scan(eng, "%%SpecCode16", "CODE_128");
        eng.complete(up2, true);
        eq("carica tutti ok: memoria NON svuotata", 2, eng.memory.size());
        eq("carica tutti ok: record restano 2", 2, up2.records);
        eq("carica tutti ok: consegnato", TeraEngine.ST_DELIVERED, up2.status);
        eq("carica tutti ok: beep", "ok", up2.beep);
        eq("carica tutti ok: messaggio non svuotata", true, up2.message.contains("non viene svuotata"));

        Outcome up3 = scan(eng, "%%SpecCode16", "CODE_128");
        eq("carica tutti ripetuto: 2 elementi ancora presenti", 2, up3.items == null ? 0 : up3.items.size());
        eng.complete(up3, true);
        eq("carica tutti ripetuto: memoria sempre 2", 2, eng.memory.size());

        Outcome clr = scan(eng, "%%SpecCode18", "CODE_128");
        eq("cancella tutti: memoria 0", 0, eng.memory.size());
        eq("cancella tutti: messaggio 2 codici", true, clr.message.contains("2 codici"));
        eq("cancella tutti: nessuna trasmissione", false, clr.awaitingAck);

        Outcome upEmpty = scan(eng, "%%SpecCode16", "CODE_128");
        eq("carica tutti con memoria vuota: nessuna trasmissione", false, upEmpty.awaitingAck);
        eq("carica tutti con memoria vuota: messaggio", true, upEmpty.message.contains("vuota"));

        Outcome rtMode = scan(eng, "%%SpecCode10", "CODE_128");
        eq("tempo reale: modo", "realtime", eng.settings.mode);
        Outcome d = scan(eng, "DIRETTO", "CODE_128");
        eq("tempo reale dopo storage: in attesa", true, d.awaitingAck);
        eq("tempo reale dopo storage: wire", "DIRETTO\r\n", d.wire);
    }

    private static void testQuantityNonGs1() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "%%SpecCode11", "CODE_128");
        scan(eng, "80725497", "CODE_128");
        TeraEngine.Record r = eng.memory.get(0);
        eq("qty non GS1: default 1", 1, TeraEngine.effectiveQuantity(r));
        eq("qty non GS1: isGs1 false", false, TeraEngine.isGs1Code(r.raw));
        eq("descrizione: default vuota", "", r.description);
        r.quantity = 10;
        eq("qty non GS1: impostata 10", 10, TeraEngine.effectiveQuantity(r));
        Outcome up = scan(eng, "%%SpecCode16", "CODE_128");
        eq("qty non GS1: upload 1 elemento", 1, up.items == null ? 0 : up.items.size());
        eq("qty non GS1: upload quantity 10", 10, up.items.get(0).quantity);
        eq("qty non GS1: copie trasmesse 10", 10, TeraEngine.transmissionCopies(up.items.get(0)));
        eq("qty non GS1: wire invariato", "80725497\r\n", up.items.get(0).wire);
        eng.complete(up, true);
        r.description = "Contenitore blu 250 g";

        // persistenza della quantita' non GS1
        String json = it.terad5100.core.MiniJson.stringify(eng.toMap());
        TeraEngine e2 = new TeraEngine();
        e2.fromMap(it.terad5100.core.MiniJson.parseObject(json));
        eq("qty non GS1: persistenza quantity 10", 10, TeraEngine.effectiveQuantity(e2.memory.get(0)));
        eq("descrizione: persistenza", "Contenitore blu 250 g", e2.memory.get(0).description);
        eq("qty non GS1: riserializza", json, it.terad5100.core.MiniJson.stringify(e2.toMap()));

        // codici GS1 con AI 37: la quantita' resta quella del codice
        TeraEngine g = new TeraEngine();
        scan(g, "%%SpecCode11", "CODE_128");
        scan(g, "01008848380237031728100810260408-0952\u001d374", "DATA_MATRIX");
        TeraEngine.Record gr = g.memory.get(0);
        eq("qty GS1: isGs1 true", true, TeraEngine.isGs1Code(gr.raw));
        eq("qty GS1: AI 37 = 4", 4, TeraEngine.effectiveQuantity(gr));
        Outcome gup = scan(g, "%%SpecCode16", "CODE_128");
        eq("qty GS1: upload quantity 4", 4, gup.items.get(0).quantity);
        eq("qty GS1: copie trasmesse 1 (AI 37)", 1, TeraEngine.transmissionCopies(gup.items.get(0)));
        eq("qty GS1: upload 1 elemento", 1, gup.items.size());
        g.complete(gup, true);
    }

    private static void testDescriptionFromCode() {
        String c1 = "010570748002336307290506101001362025**cammello a colori**";
        String c2 = "010570748002336317290530101001362025**corallo**";
        String c3 = "010570748002336317290530101001362025";
        TeraEngine eng = new TeraEngine();
        scan(eng, "%%SpecCode11", "CODE_128");
        Outcome s1 = scan(eng, c1, "DATA_MATRIX");
        eq("desc code: 1 record", 1, eng.memory.size());
        eq("desc code: raw senza marcatore", "010570748002336307290506101001362025", eng.memory.get(0).raw);
        eq("desc code: wire con descrizione fra ** **", "010570748002336307290506101001362025**cammello a colori**\r\n", s1.wire);
        eq("desc code: cammello a colori", "cammello a colori", eng.recordDescription(eng.memory.get(0)));
        scan(eng, c2, "DATA_MATRIX");
        eq("desc code: raw 2 pulito", c3, eng.memory.get(1).raw);
        eq("desc code: corallo", "corallo", eng.recordDescription(eng.memory.get(1)));
        eq("desc code: corallo sostituisce anche sul primo record", "corallo", eng.recordDescription(eng.memory.get(0)));
        scan(eng, c3, "DATA_MATRIX");
        eq("desc code: terzo senza descrizione raw", c3, eng.memory.get(2).raw);
        eq("desc code: terzo mantiene corallo", "corallo", eng.recordDescription(eng.memory.get(2)));
        eq("desc code: productKey uguale per stesso GTIN", TeraEngine.productKey(c1), TeraEngine.productKey(c3));
        Outcome upDesc = scan(eng, "%%SpecCode16", "CODE_128");
        eq("desc code: invio al PC 3 record", 3, upDesc.items == null ? 0 : upDesc.items.size());
        eq("desc code: invio al PC accoda **corallo** al terzo codice", c3 + "**corallo**\r\n", upDesc.items.get(2).wire);
        eq("desc code: invio al PC accoda **corallo** anche al primo", "010570748002336307290506101001362025**corallo**\r\n", upDesc.items.get(0).wire);
        eng.complete(upDesc, true);

        String json = it.terad5100.core.MiniJson.stringify(eng.toMap());
        TeraEngine e2 = new TeraEngine();
        e2.fromMap(it.terad5100.core.MiniJson.parseObject(json));
        eq("desc code: persistenza corallo", "corallo", e2.recordDescription(e2.memory.get(2)));
        eq("desc code: riserializza", json, it.terad5100.core.MiniJson.stringify(e2.toMap()));

        eng.setDescription(eng.memory.get(2), "nuova descrizione");
        eq("desc code: modifica manuale condivisa sul prodotto", "nuova descrizione", eng.recordDescription(eng.memory.get(0)));

        scan(eng, "%%SpecCode18", "CODE_128");
        scan(eng, c3, "DATA_MATRIX");
        eq("desc code: dopo clear memoria la vecchia descrizione non resta", "", eng.recordDescription(eng.memory.get(0)));

        // Tempo reale: il marcatore viene tolto dal codice trasmesso e la descrizione resta per il prodotto
        TeraEngine rt = new TeraEngine();
        Outcome r = scan(rt, "872183**test desc**", "CODE_128");
        eq("desc realtime: wire con descrizione", "872183**test desc**\r\n", r.wire);
        scan(rt, "%%SpecCode11", "CODE_128");
        scan(rt, "872183", "CODE_128");
        eq("desc realtime: descrizione mantenuta", "test desc", rt.recordDescription(rt.memory.get(0)));
    }

    private static void testLotExpiryMeta() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "%%SpecCode11", "CODE_128");
        scan(eng, "8055136822059", "CODE_128");
        TeraEngine.Record r = eng.memory.get(0);
        eq("lot meta: default vuoto", "", r.lotCode);
        eq("scadenza meta: default vuota", "", r.expiryDate);
        r.lotCode = "402004286";
        r.expiryDate = "2029-01-01";
        Outcome up = scan(eng, "%%SpecCode16", "CODE_128");
        eq("lot meta: wire con blocco {L:...|S:...}", "8055136822059{L:402004286|S:290101}\r\n", up.items.get(0).wire);
        eng.complete(up, true);

        String json = it.terad5100.core.MiniJson.stringify(eng.toMap());
        TeraEngine e2 = new TeraEngine();
        e2.fromMap(it.terad5100.core.MiniJson.parseObject(json));
        eq("lot meta: persistenza lotto", "402004286", e2.memory.get(0).lotCode);
        eq("scadenza meta: persistenza scadenza", "2029-01-01", e2.memory.get(0).expiryDate);
        eq("lot meta: riserializza", json, it.terad5100.core.MiniJson.stringify(e2.toMap()));

        TeraEngine full = new TeraEngine();
        scan(full, "%%SpecCode11", "CODE_128");
        scan(full, "8055136822059", "CODE_128");
        TeraEngine.Record fr = full.memory.get(0);
        full.setDescription(fr, "Vspe");
        fr.lotCode = "LOT1";
        fr.expiryDate = "2026-09-30";
        Outcome fup = scan(full, "%%SpecCode16", "CODE_128");
        eq("lot meta: wire con lotto, scadenza e descrizione", "8055136822059{L:LOT1|S:260930}**Vspe**\r\n", fup.items.get(0).wire);
        full.complete(fup, true);

        TeraEngine onlyExp = new TeraEngine();
        scan(onlyExp, "%%SpecCode11", "CODE_128");
        scan(onlyExp, "8055136822059", "CODE_128");
        onlyExp.memory.get(0).expiryDate = "2030-12-31";
        Outcome oup = scan(onlyExp, "%%SpecCode16", "CODE_128");
        eq("scadenza meta: solo scadenza", "8055136822059{S:301231}\r\n", oup.items.get(0).wire);
        onlyExp.complete(oup, true);

        TeraEngine onlyLot = new TeraEngine();
        scan(onlyLot, "%%SpecCode11", "CODE_128");
        scan(onlyLot, "8055136822059", "CODE_128");
        onlyLot.memory.get(0).lotCode = "ABC";
        Outcome lup = scan(onlyLot, "%%SpecCode16", "CODE_128");
        eq("lot meta: solo lotto", "8055136822059{L:ABC}\r\n", lup.items.get(0).wire);
        onlyLot.complete(lup, true);

        TeraEngine withProd = new TeraEngine();
        scan(withProd, "%%SpecCode11", "CODE_128");
        scan(withProd, "8055136822059", "CODE_128");
        TeraEngine.Record wr = withProd.memory.get(0);
        wr.lotCode = "LOT1";
        wr.productionDate = "2025-03-15";
        wr.expiryDate = "2026-09-30";
        Outcome wup = scan(withProd, "%%SpecCode16", "CODE_128");
        eq("data produzione meta: wire con {L:...|P:...|S:...}", "8055136822059{L:LOT1|P:250315|S:260930}\r\n", wup.items.get(0).wire);
        withProd.complete(wup, true);
        String wjson = it.terad5100.core.MiniJson.stringify(withProd.toMap());
        TeraEngine we2 = new TeraEngine();
        we2.fromMap(it.terad5100.core.MiniJson.parseObject(wjson));
        eq("data produzione meta: persistenza", "2025-03-15", we2.memory.get(0).productionDate);
        eq("data produzione meta: riserializza", wjson, it.terad5100.core.MiniJson.stringify(we2.toMap()));
    }

    private static void testPrefixSuffix() {
        TeraEngine eng = new TeraEngine();
        Outcome p = scan(eng, "%%SpecCode9A", "CODE_128");
        eq("prefix: in programmazione", "prefix", eng.pendingKind());
        eq("prefix: comando", "Add Prefix", p.commandLabel);
        scan(eng, "%%20", "CODE_128"); // spazio
        scan(eng, "%%41", "CODE_128"); // A
        scan(eng, "%%0D", "CODE_128"); // CR
        eq("prefix: buffer", " A\r", eng.pendingBuffer());
        Outcome f = scan(eng, "%%SpecCode9A", "CODE_128");
        eq("prefix: confermato", " A\r", eng.settings.prefix);
        eq("prefix: fine programmazione", null, eng.pendingKind());
        eq("prefix: etichetta conferma", "Add Prefix", f.commandLabel);
        eq("prefix: wire con Enter (set 0)", " A\rX\r\n", eng.formatWire("X", "CODE_128", clock));

        // Add Suffix con TAB
        scan(eng, "%%SpecCode9B", "CODE_128");
        scan(eng, "%%09", "CODE_128");
        scan(eng, "%%SpecCode9B", "CODE_128");
        eq("suffix: TAB", "\t", eng.settings.suffix);
        eq("suffix: wire", " A\rX\t\r\n", eng.formatWire("X", "CODE_128", clock));

        // Add Prefix + codice normale: cancella il prefisso e prosegue col codice
        scan(eng, "%%SpecCode9A", "CODE_128");
        scan(eng, "%%5A", "CODE_128"); // Z (non confermato)
        Outcome normal = scan(eng, "12345", "CODE_128");
        eq("prefix: cancellato da codice normale", "", eng.settings.prefix);
        eq("prefix: il codice normale viene trasmesso", "12345\t\r\n", normal.wire);
        eq("prefix: messaggio di cancellazione", true, normal.message.startsWith("Configurazione del prefisso cancellata"));

        // Add Prefix poi Add Suffix: conferma prefisso e apre suffisso
        scan(eng, "%%SpecCode9A", "CODE_128");
        scan(eng, "%%48", "CODE_128"); // H
        Outcome sw = scan(eng, "%%SpecCode9B", "CODE_128");
        eq("prefix->suffix: prefisso H", "H", eng.settings.prefix);
        eq("prefix->suffix: ora suffisso", "suffix", eng.pendingKind());
        eq("prefix->suffix: messaggio", true, sw.message.contains("Ora scansiona"));
        scan(eng, "%%3B", "CODE_128"); // ;
        scan(eng, "%%SpecCode9B", "CODE_128");
        eq("prefix->suffix: suffisso ;", ";", eng.settings.suffix);
        eq("prefix->suffix: wire", "HX;\t\r\n".replace("\t", ""), eng.formatWire("X", "CODE_128", clock));

        // Limite 32 caratteri
        TeraEngine e2 = new TeraEngine();
        scan(e2, "%%SpecCode9B", "CODE_128");
        for (int i = 0; i < 40; i++) scan(e2, "%%41", "CODE_128");
        scan(e2, "%%SpecCode9B", "CODE_128");
        eq("suffix: max 32 caratteri", 32, e2.settings.suffix.length());

        // Timeout 20 s: conferma automatica del prefisso
        TeraEngine e3 = new TeraEngine();
        clock += 1000;
        long t0 = clock;
        e3.process(new Input("%%SpecCode9A", "CODE_128", t0));
        e3.process(new Input("%%4B", "CODE_128", t0 + 1000)); // K
        clock = t0 + 25000;
        Outcome after = e3.process(new Input("DOPO", "CODE_128", t0 + 23000));
        eq("timeout 20s: prefisso confermato", "K", e3.settings.prefix);
        eq("timeout 20s: codice proseguito", "KDOPO\r\n", after.wire);
    }

    private static void testHide() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "%%SpecCodeA0", "CODE_128");
        eq("hide: programmazione primi", "hide_first", eng.pendingKind());
        Outcome h = scan(eng, "%%02", "CODE_128");
        eq("hide: primi 2", 2, eng.settings.hideFirst);
        eq("hide: etichetta", "Nascondi i primi caratteri", h.commandLabel);
        eq("hide: wire ABCDEF", "CDEF\r\n", eng.formatWire("ABCDEF", "CODE_128", clock));
        scan(eng, "%%SpecCodeA1", "CODE_128");
        scan(eng, "%%03", "CODE_128");
        eq("hide: ultimi 3", 3, eng.settings.hideLast);
        eq("hide: primi 2 + ultimi 3 su ABCDEF", "C\r\n", eng.formatWire("ABCDEF", "CODE_128", clock));
        eq("hide: primi 2 + ultimi 3 su ABCDEFGH", "CDE\r\n", eng.formatWire("ABCDEFGH", "CODE_128", clock));
        // codice normale senza cifre: azzera e prosegue
        scan(eng, "%%SpecCodeA0", "CODE_128");
        Outcome n = scan(eng, "1234", "CODE_128");
        eq("hide: azzerato da codice normale", 0, eng.settings.hideFirst);
        eq("hide: ultimi restano 3", 3, eng.settings.hideLast);
        eq("hide: codice proseguito", "1\r\n", n.wire);
        eq("hide: nota", true, n.message.startsWith("Impostazione"));
        // 16 cifre
        scan(eng, "%%SpecCodeA1", "CODE_128");
        scan(eng, "%%10", "CODE_128");
        eq("hide: 16 cifre", 16, eng.settings.hideLast);
        eq("hide: stringa piu' corta -> vuota", "\r\n", eng.formatWire("CIAO", "CODE_128", clock));
    }

    private static void testConversionAndTerminators() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "%%SpecCodeA4", "CODE_128");
        eq("conversione: maiuscolo", "ABC-123\r\n", eng.formatWire("abc-123", "CODE_128", clock));
        scan(eng, "%%SpecCodeA3", "CODE_128");
        eq("conversione: minuscolo", "abc-123\r\n", eng.formatWire("ABC-123", "CODE_128", clock));
        scan(eng, "%%SpecCodeA6", "CODE_128");
        eq("conversione: inverti", "AbC-123\r\n", eng.formatWire("aBc-123", "CODE_128", clock));
        scan(eng, "%%SpecCodeA5", "CODE_128");
        eq("conversione: off", "abc-123\r\n", eng.formatWire("abc-123", "CODE_128", clock));

        scan(eng, "%%SpecCode9D", "CODE_128");
        eq("terminatore LF", "X\n", eng.formatWire("X", "CODE_128", clock));
        scan(eng, "%%SpecCode9C", "CODE_128");
        eq("terminatore CR", "X\r", eng.formatWire("X", "CODE_128", clock));
        scan(eng, "%%SpecCodeA2", "CODE_128");
        eq("terminatore TAB", "X\t", eng.formatWire("X", "CODE_128", clock));
        scan(eng, "%%SpecCode9F", "CODE_128");
        eq("terminatore nessuno", "X", eng.formatWire("X", "CODE_128", clock));
        scan(eng, "%%SpecCode9E", "CODE_128");
        eq("terminatore LF&CR", "X\r\n", eng.formatWire("X", "CODE_128", clock));
    }

    private static void testCodeIdAndGs() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "A8E7A1", "CODE_128");
        eq("codeId: on", true, eng.settings.codeId);
        eq("codeId: Code128 = j", "j12345\r\n", eng.formatWire("12345", "CODE_128", clock));
        eq("codeId: QR = s", "sHELLO\r\n", eng.formatWire("HELLO", "QR_CODE", clock));
        eq("codeId: EAN13 = d", "d8001234567890\r\n", eng.formatWire("8001234567890", "EAN_13", clock));
        eq("codeId: Code39 = b", "bABC\r\n", eng.formatWire("ABC", "CODE_39", clock));
        eq("codeId: EAN8 = D", "D96385074\r\n", eng.formatWire("96385074", "EAN_8", clock));
        eq("codeId: UPC-A = c", "c036000291452\r\n", eng.formatWire("036000291452", "UPC_A", clock));
        eq("codeId: UPC-E = E", "E425261\r\n", eng.formatWire("04252614", "UPC_E", clock));
        scan(eng, "A8E7A0", "CODE_128");
        eq("codeId: off", "12345\r\n", eng.formatWire("12345", "CODE_128", clock));

        // GS replacement: default Off come nel manuale (il GS non viene trasmesso)
        eq("GS default (Off): rimosso", "0101234567890128ABC\r\n", eng.formatWire("0101234567890128\u001dABC", "CODE_128", clock));
        scan(eng, "%%SpecCodeEF", "CODE_128");
        eq("GS on: mantenuto", "0101234567890128\u001dABC\r\n", eng.formatWire("0101234567890128\u001dABC", "CODE_128", clock));
        scan(eng, "%%SpecCodeEE", "CODE_128");
        eq("GS off di nuovo: rimosso", "0101234567890128ABC\r\n", eng.formatWire("0101234567890128\u001dABC", "CODE_128", clock));

        // FNC1 iniziale (GS 0x1D davanti al codice GS1) rimosso; nessuna normalizzazione: il codice
        // trasmesso e' quello letto, nell'ordine originale, con i soli settaggi del manuale
        TeraEngine e0 = new TeraEngine();
        Outcome fnc = scan(e0, "\u001d01008848380237031728100810260408-0952", "DATA_MATRIX");
        eq("FNC1 iniziale rimosso dal codice", "01008848380237031728100810260408-0952", fnc.raw);
        eq("codice trasmesso = codice letto, ordine originale (01,17,10)",
                "01008848380237031728100810260408-0952\r\n", fnc.wire);

        // Con Sostituzione GS Off (default manuale) il GS interno viene rimosso: numeri in ordine
        Outcome gsKeep = scan(e0, "010404950049779410402004286\u001d112401281729010137352402775023", "QR_CODE");
        eq("GS interno rimosso (GS Off), ordine originale",
                "010404950049779410402004286112401281729010137352402775023\r\n", gsKeep.wire);

        // Codice non GS1: trasmesso invariato
        Outcome plain = scan(e0, "ART-001", "QR_CODE");
        eq("codice non GS1 trasmesso invariato", "ART-001\r\n", plain.wire);

        // Terminatore Nessuno (%%SpecCode9F): nessun carattere in coda, unica riga senza Invio
        e0.settings.set("terminator", "none");
        Outcome noTerm = scan(e0, "01008848380237031728100810260408-0952", "DATA_MATRIX");
        eq("terminatore Nessuno: nessun \\r\\n in coda", "01008848380237031728100810260408-0952", noTerm.wire);

        // Nessun a capo intermedio: CR/LF dentro il codice vengono tolti; il terminatore LF & CR
        // (default manuale) manda a capo una volta al termine di ogni lettura
        TeraEngine eNl = new TeraEngine();
        Outcome nl = scan(eNl, "(01)08000246006851\n(10)250241\r\n(17)300331", "MANUAL");
        eq("a capo intermedi nel codice rimossi", "(01)08000246006851(10)250241(17)300331", nl.raw);
        eq("parentesi non rimosse (come la pistola); codice va a capo alla fine (LF & CR)",
                "(01)08000246006851(10)250241(17)300331\r\n", nl.wire);
    }

    private static void testEanUpc() {
        TeraEngine eng = new TeraEngine();
        eq("UPC-A default: 12 cifre", "036000291452", eng.applySymbologyOptions("036000291452", "UPC_A"));
        scan(eng, "6DB770", "CODE_128");
        eq("UPC-A senza cifra di sistema", "36000291452", eng.applySymbologyOptions("036000291452", "UPC_A"));
        scan(eng, "6DB7D0", "CODE_128");
        eq("UPC-A senza sistema ne' check", "3600029145", eng.applySymbologyOptions("036000291452", "UPC_A"));
        scan(eng, "6DB771", "CODE_128");
        scan(eng, "6DB7D1", "CODE_128");
        eq("UPC-A ripristinato", "036000291452", eng.applySymbologyOptions("036000291452", "UPC_A"));
        scan(eng, "6DB7A1", "CODE_128");
        eq("UPC-A -> EAN-13", "0036000291452", eng.applySymbologyOptions("036000291452", "UPC_A"));
        scan(eng, "6DB7A0", "CODE_128");

        eq("UPC-E default: 6 cifre", "425261", eng.applySymbologyOptions("04252614", "UPC_E"));
        scan(eng, "6DB791", "CODE_128");
        eq("UPC-E con cifra di sistema", "0425261", eng.applySymbologyOptions("04252614", "UPC_E"));
        scan(eng, "6DB7C1", "CODE_128");
        eq("UPC-E con sistema e check", "04252614", eng.applySymbologyOptions("04252614", "UPC_E"));
        scan(eng, "6DB790", "CODE_128");
        scan(eng, "6DB7C0", "CODE_128");
        scan(eng, "6DB7B1", "CODE_128");
        eq("UPC-E -> UPC-A", "042100005264", eng.applySymbologyOptions("04252614", "UPC_E"));
        eq("UPC-A di un altro UPC-E", "012345000065", TeraEngine.upceToUpca("01234565"));
        scan(eng, "6DB7B0", "CODE_128");

        eq("EAN-13 default: 13 cifre", "8001234567890", eng.applySymbologyOptions("8001234567890", "EAN_13"));
        scan(eng, "6DF780", "CODE_128");
        eq("EAN-13 senza check", "800123456789", eng.applySymbologyOptions("8001234567890", "EAN_13"));
        scan(eng, "6DF781", "CODE_128");
        eq("EAN-8 default: 8 cifre", "96385074", eng.applySymbologyOptions("96385074", "EAN_8"));
        scan(eng, "6DF760", "CODE_128");
        eq("EAN-8 senza check", "9638507", eng.applySymbologyOptions("96385074", "EAN_8"));
        scan(eng, "6DF761", "CODE_128");
        scan(eng, "6DB781", "CODE_128");
        eq("EAN-8 -> EAN-13", "0000096385074", eng.applySymbologyOptions("96385074", "EAN_8"));
        scan(eng, "6DB780", "CODE_128");
        eq("EAN-8 di nuovo 8 cifre", "96385074", eng.applySymbologyOptions("96385074", "EAN_8"));
    }

    private static void testSymbologies() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "FFFEF8", "CODE_128"); // tutte 2D off
        eq("tutte 2D off: qr", false, eng.settings.sym("qr"));
        eq("tutte 2D off: pdf417", false, eng.settings.sym("pdf417"));
        eq("tutte 2D off: code128 resta on", true, eng.settings.sym("code128"));
        scan(eng, "FFFEF9", "CODE_128");
        eq("tutte 2D on: qr", true, eng.settings.sym("qr"));
        eq("tutte 2D on: aztec", true, eng.settings.sym("aztec"));
        scan(eng, "FFFEFC", "CODE_128"); // tutte off
        eq("tutte off: code128", false, eng.settings.sym("code128"));
        eq("tutte off: qr", false, eng.settings.sym("qr"));
        scan(eng, "FFFEFD", "CODE_128"); // tutte on
        eq("tutte on: itf", true, eng.settings.sym("itf"));
        eq("tutte on: hanxin", true, eng.settings.sym("hanxin"));
        Outcome offData = scan(eng, "12345678", "DATA_MATRIX");
        eq("tutte on: DataMatrix letto", TeraEngine.ST_PENDING, offData.status);
        eng.complete(offData, true);

        scan(eng, "66B790", "CODE_128"); // Data Matrix off
        eq("DataMatrix off", false, TeraEngine.isFormatEnabled(eng.settings, "DATA_MATRIX"));
        Outcome ign = scan(eng, "12345678", "DATA_MATRIX");
        eq("DataMatrix disabilitato: ignorato", TeraEngine.ST_IGNORED, ign.status);
        eq("DataMatrix disabilitato: nessun beep", "none", ign.beep);
        scan(eng, "66B791", "CODE_128");
        eq("DataMatrix on", true, TeraEngine.isFormatEnabled(eng.settings, "DATA_MATRIX"));

        scan(eng, "667790", "CODE_128"); // Code128 off
        eq("Code128 off: gating", false, TeraEngine.isFormatEnabled(eng.settings, "CODE_128"));
        scan(eng, "667791", "CODE_128");

        scan(eng, "FFFEFC", "CODE_128");
        scan(eng, "6677C1", "CODE_128"); // EAN/UPC on
        eq("dopo tutte off + EAN/UPC on: EAN13 ancora off", false, TeraEngine.isFormatEnabled(eng.settings, "EAN_13"));
        scan(eng, "668771", "CODE_128"); // EAN-13 on
        scan(eng, "6687A1", "CODE_128"); // EAN-8 on
        scan(eng, "6687C1", "CODE_128"); // UPC-A on
        scan(eng, "668761", "CODE_128"); // UPC-E on
        eq("EAN/UPC on: EAN13", true, TeraEngine.isFormatEnabled(eng.settings, "EAN_13"));
        eq("EAN/UPC on: UPC-E", true, TeraEngine.isFormatEnabled(eng.settings, "UPC_E"));
        scan(eng, "668770", "CODE_128"); // EAN-13 off
        eq("EAN-13 off", false, TeraEngine.isFormatEnabled(eng.settings, "EAN_13"));
        eq("EAN-8 ancora on", true, TeraEngine.isFormatEnabled(eng.settings, "EAN_8"));
        scan(eng, "668771", "CODE_128");
        scan(eng, "6677C0", "CODE_128"); // famiglia EAN/UPC off
        eq("famiglia EAN/UPC off: EAN13", false, TeraEngine.isFormatEnabled(eng.settings, "EAN_13"));
        scan(eng, "6677C1", "CODE_128");

        // Impostazione diretta symbologia
        Outcome sq = scan(eng, "66C780", "CODE_128");
        eq("QR off: label", "QR Code: Off", sq.commandLabel);
        eq("QR off: gating", false, TeraEngine.isFormatEnabled(eng.settings, "QR_CODE"));
        scan(eng, "66C781", "CODE_128");

        List<String> fmts = TeraEngine.enabledZxingFormats(new Settings());
        check("formati ZXing di default: QR", fmts.contains("QR_CODE"), fmts.toString());
        check("formati ZXing di default: DataMatrix", fmts.contains("DATA_MATRIX"), fmts.toString());
        check("formati ZXing di default: no ITF", !fmts.contains("ITF"), fmts.toString());
        check("formati ZXing di default: Code39", fmts.contains("CODE_39"), fmts.toString());
    }

    private static void testEscapeSets() {
        TeraEngine eng = new TeraEngine();
        // prefisso con LF (DEC 10)
        scan(eng, "%%SpecCode9A", "CODE_128");
        scan(eng, "%%0A", "CODE_128");
        scan(eng, "%%SpecCode9A", "CODE_128");
        eq("escape set default 0: DEC 10 = Enter", "\rX\r\n", eng.formatWire("X", "CODE_128", clock));
        scan(eng, "%%SpecCodeBA0001", "CODE_128");
        eq("escape set 1: DEC 10 = Enter", "\rX\r\n", eng.formatWire("X", "CODE_128", clock));
        scan(eng, "%%SpecCodeBA0002", "CODE_128");
        eq("escape set 2: DEC 10 = Ctrl+P", "\u0010X\r\n", eng.formatWire("X", "CODE_128", clock));
        scan(eng, "%%SpecCodeBA0004", "CODE_128");
        eq("escape set 4: DEC 10 = Freccia giu (nessun byte)", "X\r\n", eng.formatWire("X", "CODE_128", clock));
        eq("escape set 4: nome tasto", "Freccia giu", it.terad5100.core.EscapeChart.keyName(4, 10));
        scan(eng, "%%SpecCodeBA0003", "CODE_128");
        eq("escape set 3: DEC 10 = Alt+010", "\nX\r\n", eng.formatWire("X", "CODE_128", clock));
        eq("escape set 3: DEC 1 = Alt+001", "\u0001", it.terad5100.core.EscapeChart.wireForControl(3, 1));
        eq("escape set 2: DEC 27 = Ctrl+[", "\u001b", it.terad5100.core.EscapeChart.wireForControl(2, 27));
        eq("escape set 0: DEC 1 = NULL", "", it.terad5100.core.EscapeChart.wireForControl(0, 1));
        eq("escape set 4: DEC 1 = Keypad Invio", "\r", it.terad5100.core.EscapeChart.wireForControl(4, 1));
        eq("escape set 4: DEC 12 = delete", "\u007f", it.terad5100.core.EscapeChart.wireForControl(4, 12));
        eq("escape set 0: DEC 27 = Esc", "\u001b", it.terad5100.core.EscapeChart.wireForControl(0, 27));
        eq("escape set 0: DEC 29 = Alt+029 (GS)", "\u001d", it.terad5100.core.EscapeChart.wireForControl(0, 29));
    }

    private static void testMisc() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "%%SpecCode9A", "CODE_128");
        scan(eng, "%%4B", "CODE_128");
        scan(eng, "%%SpecCode9A", "CODE_128");
        Outcome co = scan(eng, "%%SpecCode93", "CODE_128"); // factory default
        eq("factory: prefisso azzerato", "", eng.settings.prefix);
        eq("factory: escapeSet 0", 0, eng.settings.escapeSet);
        eq("factory: pending null", null, eng.pendingKind());

        // carattere appendice senza comando attivo
        Outcome orphan = scan(eng, "%%41", "CODE_128");
        eq("appendice orfana: errore config", TeraEngine.ST_CONFIG_ERROR, orphan.status);
        eq("appendice orfana: 3 bip", "error", orphan.beep);

        // timestamp
        scan(eng, "%%SpecCodeC1", "CODE_128");
        String w = eng.formatWire("ABC", "CODE_128", clock);
        check("timestamp prefisso", w.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2} ABC\\r\\n"), w);
        scan(eng, "%%SpecCodeC2", "CODE_128");
        w = eng.formatWire("ABC", "CODE_128", clock);
        check("timestamp dopo", w.matches("ABC \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\r\\n"), w);
        scan(eng, "%%SpecCodeC0", "CODE_128");
        eq("timestamp off", "ABC\r\n", eng.formatWire("ABC", "CODE_128", clock));

        // layout
        Outcome lay = scan(eng, "%%SpecCode44", "CODE_128");
        eq("layout IT", "IT", eng.settings.layout);
        eq("layout label", "Layout: Italia", lay.commandLabel);
        scan(eng, "%%SpecCode40", "CODE_128");

        // batteria: 100 trasmissioni -> 96%
        TeraEngine e2 = new TeraEngine();
        for (int i = 0; i < 100; i++) {
            Outcome o = scan(e2, "C" + i, "CODE_128");
            e2.complete(o, true);
        }
        eq("batteria dopo 100 scansioni", 96, e2.battery);
        e2.chargeBattery();
        eq("rica: batteria 100", 100, e2.battery);

        // pairing
        Outcome pr = scan(e2, "%%SpecCode99", "CODE_128");
        eq("pairing: led blu lampeggiante", true, pr.ledBlueBlink);
        eq("pairing: flag", true, e2.pairingActive);

        // manuale: formato MANUAL non filtrato
        scan(e2, "FFFEFC", "CODE_128"); // tutte off
        Outcome man = scan(e2, "test-manuale", "MANUAL");
        eq("manuale: sempre trasmesso", TeraEngine.ST_PENDING, man.status);
        eq("manuale: wire", "test-manuale\r\n", man.wire);
        // un comando di configurazione funziona anche con simbologie off
        Outcome cmd = scan(e2, "%%SpecCode10", "CODE_128");
        eq("comando con simbologie off", TeraEngine.ST_CONFIG, cmd.status);
    }

    private static void testInterface() {
        // rimozione di un singolo record dalla memoria (pulsante ✕ del riquadro MEMORIA)
        TeraEngine em = new TeraEngine();
        scan(em, "%%SpecCode11", "CODE_128");
        scan(em, "RIGA-1", "CODE_128");
        scan(em, "RIGA-2", "CODE_128");
        scan(em, "RIGA-3", "CODE_128");
        eq("memoria: 3 record prima della rimozione", 3, em.memory.size());
        eq("rimozione record 1: esito", true, em.removeRecord(1));
        eq("rimozione record 1: restano 2", 2, em.memory.size());
        eq("rimozione record 1: primo record", "RIGA-1", em.memory.get(0).raw);
        eq("rimozione record 1: secondo record", "RIGA-3", em.memory.get(1).raw);
        eq("rimozione indice non valido", false, em.removeRecord(5));
        eq("rimozione indice negativo", false, em.removeRecord(-1));
        Outcome rt = scan(em, "%%SpecCode17", "CODE_128");
        eq("record totali dopo rimozione", "Record totali: 2\r\n", rt.wire);
        engComplete(em, rt);

        TeraEngine eng = new TeraEngine();
        eq("default: interfaccia 2.4G", "2.4g", eng.settings.iface);
        Outcome a = scan(eng, "%%SpecCodeAE", "CODE_128");
        eq("USB-COM: interfaccia", "usb-com", eng.settings.iface);
        eq("USB-COM: etichetta", "Connessione COM virtuale (USB-COM)", a.commandLabel);
        eq("USB-COM: messaggio", true, a.message.contains("COM virtuale"));
        eq("USB-COM: esito config", TeraEngine.ST_CONFIG, a.status);
        eq("USB-COM: wire invariato", "ABC-123\r\n", eng.formatWire("ABC-123", "CODE_128", clock));
        Outcome d = scan(eng, "DATI-COM", "CODE_128");
        eq("USB-COM: il dato viene trasmesso come sempre", true, d.awaitingAck);
        eq("USB-COM: wire del dato", "DATI-COM\r\n", d.wire);
        eng.complete(d, true);
        eq("USB-COM: consegnato", TeraEngine.ST_DELIVERED, d.status);
        // persistenza dell'interfaccia
        TeraEngine e2 = new TeraEngine();
        e2.fromMap(it.terad5100.core.MiniJson.parseObject(it.terad5100.core.MiniJson.stringify(eng.toMap())));
        eq("USB-COM: persistenza", "usb-com", e2.settings.iface);
        Outcome b = scan(eng, "%%SpecCodeA8", "CODE_128");
        eq("2.4G: interfaccia", "2.4g", eng.settings.iface);
        eq("2.4G: etichetta", "2.4G Connessione wireless", b.commandLabel);
        // il default di fabbrica riporta l'interfaccia a 2.4G
        scan(eng, "%%SpecCodeAE", "CODE_128");
        scan(eng, "%%SpecCode93", "CODE_128");
        eq("USB-COM: predefinito di fabbrica", "2.4g", eng.settings.iface);
    }

    private static void testPersistence() {
        TeraEngine eng = new TeraEngine();
        scan(eng, "%%SpecCode11", "CODE_128");
        scan(eng, "MEM-1", "CODE_128");
        scan(eng, "%%SpecCode9B", "CODE_128");
        scan(eng, "%%21", "CODE_128");
        scan(eng, "%%SpecCode9B", "CODE_128");
        scan(eng, "A8E7A1", "CODE_128");
        scan(eng, "6DB7A1", "CODE_128");
        scan(eng, "66C780", "CODE_128");
        String json = it.terad5100.core.MiniJson.stringify(eng.toMap());
        TeraEngine e2 = new TeraEngine();
        e2.fromMap(it.terad5100.core.MiniJson.parseObject(json));
        eq("persistenza: modo", "storage", e2.settings.mode);
        eq("persistenza: memoria", 1, e2.memory.size());
        eq("persistenza: record raw", "MEM-1", e2.memory.get(0).raw);
        eq("persistenza: suffisso", "!", e2.settings.suffix);
        eq("persistenza: codeId", true, e2.settings.codeId);
        eq("persistenza: upcaToEan13", true, e2.settings.optBool("upcaToEan13"));
        eq("persistenza: qr off", false, e2.settings.sym("qr"));
        eq("persistenza: riserializza", json, it.terad5100.core.MiniJson.stringify(e2.toMap()));
        // JSON con caratteri di controllo nel suffisso
        TeraEngine e3 = new TeraEngine();
        scan(e3, "%%SpecCode9A", "CODE_128");
        scan(e3, "%%0D", "CODE_128");
        scan(e3, "%%SpecCode9A", "CODE_128");
        String j3 = it.terad5100.core.MiniJson.stringify(e3.toMap());
        TeraEngine e4 = new TeraEngine();
        e4.fromMap(it.terad5100.core.MiniJson.parseObject(j3));
        eq("persistenza: controllo CR nel prefisso", "\r", e4.settings.prefix);
    }
}
