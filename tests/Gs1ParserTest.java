import it.terad5100.core.Gs1Parser;

/**
 * Test JVM dell'interpretazione GS1/UDI (Gs1Parser): codici farmaceutici/Dispositivi Medici con
 * prodotto GTIN, lotto, scadenza, data di produzione, seriale, quantità, paese di origine.
 * Uso: java -cp build/testclasses Gs1ParserTest
 */
public final class Gs1ParserTest {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean cond, String detail) {
        if (cond) { passed++; System.out.println("OK   " + name); }
        else { failed++; System.out.println("FAIL " + name + (detail == null ? "" : " — " + detail)); }
    }

    private static Gs1Parser.Field find(Gs1Parser.Result r, String ai) {
        for (Gs1Parser.Field f : r.fields) if (ai.equals(f.ai)) return f;
        return null;
    }

    private static boolean has(Gs1Parser.Result r, String ai, String value, String display) {
        Gs1Parser.Field f = find(r, ai);
        return f != null && (value == null || value.equals(f.value)) && (display == null || display.equals(f.display));
    }

    private static String dump(Gs1Parser.Result r) {
        StringBuilder sb = new StringBuilder();
        for (Gs1Parser.Field f : r.fields) sb.append("(").append(f.ai).append(")=").append(f.value).append("->").append(f.display).append(" ").append(f.note).append("; ");
        return sb.toString();
    }

    public static void main(String[] args) {
        // 1) UDI della foto (Data Matrix GS1): (01)08000246006851 (10)250241 (17)300331
        Gs1Parser.Result r = Gs1Parser.parse("010800024600685110250241\u001d17300331");
        check("foto: riconosciuto GS1", r.gs1 && r.note.isEmpty(), r.note);
        check("foto: 3 campi (prodotto, lotto, scadenza)", r.fields.size() == 3, dump(r));
        check("foto: prodotto (GTIN)", has(r, "01", "08000246006851", "08000246006851"), dump(r));
        check("foto: cifra di controllo GTIN OK", find(r, "01") != null && "Cifra di controllo OK".equals(find(r, "01").note), dump(r));
        check("foto: lotto 250241", has(r, "10", "250241", "250241"), dump(r));
        check("foto: scadenza 31/03/2030", has(r, "17", "300331", "31/03/2030"), dump(r));
        check("foto: etichetta Lotto", find(r, "10") != null && "Lotto".equals(find(r, "10").label), dump(r));
        check("foto: etichetta Scadenza", find(r, "17") != null && find(r, "17").label.startsWith("Scadenza"), dump(r));

        // 2) stesso codice in formato HRI con parentesi
        Gs1Parser.Result p = Gs1Parser.parse("(01)08000246006851(10)250241(17)300331");
        check("HRI con parentesi: lotto e scadenza", p.gs1 && has(p, "10", "250241", "250241") && has(p, "17", "300331", "31/03/2030"), dump(p));

        // 3) QR GS1 con separatore GS
        Gs1Parser.Result q = Gs1Parser.parse("010404950049779410402004286\u001d17290101");
        check("QR GS1: GTIN, lotto, scadenza 01/01/2029", has(q, "01", "04049500497794", "04049500497794")
                && has(q, "10", "402004286", "402004286") && has(q, "17", "290101", "01/01/2029"), dump(q));

        // 4) giorno 00 = ultimo giorno del mese (febbraio 2029 non bisestile -> 28)
        Gs1Parser.Result feb = Gs1Parser.parse("010800024600685110LOT1\u001d17290200");
        check("data 290200: 28/02/2029 (giorno 00 = fine mese)", has(feb, "17", "290200", "28/02/2029"), dump(feb));

        // 5) data non valida
        Gs1Parser.Result inv = Gs1Parser.parse("010800024600685110LOT1\u001d17291300");
        check("data 291300: mese non valido segnalato", find(inv, "17") != null && find(inv, "17").note.contains("Mese non valido"), dump(inv));

        // 6) GTIN con cifra di controllo errata
        Gs1Parser.Result bad = Gs1Parser.parse("(01)08000246006852(10)250241");
        check("GTIN errato: cifra di controllo segnalata", find(bad, "01") != null && find(bad, "01").note.startsWith("Cifra di controllo errata"), dump(bad));

        // 7) AI aggiuntivi: produzione, seriale, quantità, paese di origine
        Gs1Parser.Result more = Gs1Parser.parse("(01)08000246006851(11)240115(17)300331(10)250241(21)SER12345(30)10(422)380");
        check("AI 11 produzione 15/01/2024", has(more, "11", "240115", "15/01/2024"), dump(more));
        check("AI 21 seriale SER12345", has(more, "21", "SER12345", "SER12345"), dump(more));
        check("AI 30 quantità 10", has(more, "30", "10", "10"), dump(more));
        check("AI 422 paese Italia (380)", has(more, "422", "380", "Italia (380)"), dump(more));

        // 8) serializzato: GS separa lotto variabile e seriale
        Gs1Parser.Result gs = Gs1Parser.parse("010800024600685110250241\u001d21SER-9");
        check("GS separa lotto e seriale", has(gs, "10", "250241", "250241") && has(gs, "21", "SER-9", "SER-9"), dump(gs));

        // 9) codici non GS1
        Gs1Parser.Result ng = Gs1Parser.parse("ART-001");
        check("non GS1 (ART-001): nessun campo", !ng.gs1 && ng.fields.isEmpty() && !ng.note.isEmpty(), ng.note);
        Gs1Parser.Result url = Gs1Parser.parse("https://www.notamix.it");
        check("QR URL: nessun campo GS1", !url.gs1 && url.fields.isEmpty(), url.note);

        // 10) identificatore di simbologia ]d2 davanti al codice
        Gs1Parser.Result sym = Gs1Parser.parse("]d2010800024600685110250241\u001d17300331");
        check("identificatore ]d2 ignorato", has(sym, "01", "08000246006851", "08000246006851") && has(sym, "17", "300331", "31/03/2030"), dump(sym));

        // 11) campo variabile finale senza GS
        Gs1Parser.Result tr = Gs1Parser.parse("010800024600685110ABCDEFGHI");
        check("AI 10 variabile fino a fine codice", tr.gs1 && has(tr, "10", "ABCDEFGHI", "ABCDEFGHI"), dump(tr));

        // 12) codice con parentesi ma AI sconosciuto
        Gs1Parser.Result unk = Gs1Parser.parse("(01)08000246006851(99X)123");
        check("AI con parentesi non valido: campo valido mantenuto", unk.gs1 && has(unk, "01", "08000246006851", "08000246006851"), dump(unk));

        // 13) codice farmaceutico reale (foto): lotto "260408-0952" con prefisso data di produzione
        Gs1Parser.Result ph = Gs1Parser.parse("\u001d01008848380237031728100810260408-0952");
        check("farmaco: riconosciuto GS1", ph.gs1, ph.note);
        check("farmaco: codice GTIN 00884838023703", "00884838023703".equals(ph.gtin), ph.gtin);
        check("farmaco: cifra di controllo GTIN OK", ph.gtinCheckOk, "");
        check("farmaco: data di scadenza 08/10/2028", "08/10/2028".equals(ph.expiryDate), ph.expiryDate);
        check("farmaco: data di produzione 08/04/2026 dal prefisso del lotto", "08/04/2026".equals(ph.productionDate) && ph.productionFromLot, ph.productionDate);
        check("farmaco: lotto 0952 (senza il prefisso data)", "0952".equals(ph.lot), ph.lot);
        Gs1Parser.Result ph2 = Gs1Parser.parse("01008848380237031728100810260408-0952");
        check("farmaco senza GS iniziale: stessi valori", "00884838023703".equals(ph2.gtin) && "08/04/2026".equals(ph2.productionDate)
                && "08/10/2028".equals(ph2.expiryDate) && "0952".equals(ph2.lot), ph2.lot);
        // con AI 11 esplicito il lotto non viene toccato
        Gs1Parser.Result ph3 = Gs1Parser.parse("(01)00884838023703(11)260408(17)281008(10)260408-0952");
        check("AI 11 esplicito: produzione 08/04/2026 e lotto invariato", "08/04/2026".equals(ph3.productionDate)
                && !ph3.productionFromLot && "260408-0952".equals(ph3.lot), ph3.lot);
        // lotto che inizia con 6 cifre ma non e' una data valida: nessuno split
        Gs1Parser.Result ph4 = Gs1Parser.parse("(01)00884838023703(17)281008(10)261399-0952");
        check("lotto con prefisso non-data: resta invariato", "261399-0952".equals(ph4.lot) && ph4.productionDate.isEmpty(), ph4.lot);

        // 15) normalizzazione per ambiente di testo libero: (01)codice(10)lotto(17)scadenza(11)produzione
        check("normalizza farmaco: (01)(10)(17)(11) in ordine",
                "(01)00884838023703(10)0952(17)08/10/2028(11)08/04/2026".equals(Gs1Parser.normalizeHri("\u001d01008848380237031728100810260408-0952")),
                String.valueOf(Gs1Parser.normalizeHri("\u001d01008848380237031728100810260408-0952")));
        check("normalizza UDI fra parentesi con spazi",
                "(01)08000246006851(10)250241(17)31/03/2030".equals(Gs1Parser.normalizeHri("(01)08000246006851 (10)250241 (17)300331")),
                String.valueOf(Gs1Parser.normalizeHri("(01)08000246006851 (10)250241 (17)300331")));
        check("normalizza UDI con GS: lotto prima di scadenza",
                "(01)08000246006851(10)250241(17)31/03/2030".equals(Gs1Parser.normalizeHri("010800024600685110250241\u001d17300331")),
                String.valueOf(Gs1Parser.normalizeHri("010800024600685110250241\u001d17300331")));
        check("normalizza con AI 11 esplicito e altri AI in coda",
                "(01)08000246006851(10)250241(17)31/03/2030(11)15/01/2024(21)SER12345(30)10(422)380"
                        .equals(Gs1Parser.normalizeHri("(01)08000246006851(11)240115(17)300331(10)250241(21)SER12345(30)10(422)380")),
                String.valueOf(Gs1Parser.normalizeHri("(01)08000246006851(11)240115(17)300331(10)250241(21)SER12345(30)10(422)380")));
        check("normalizza QR GS1 con GS", Gs1Parser.normalizeHri("010404950049779410402004286\u001d112401281729010137352402775023") != null
                && Gs1Parser.normalizeHri("010404950049779410402004286\u001d112401281729010137352402775023").startsWith(
                "(01)04049500497794(10)402004286(17)01/01/2029(11)28/01/2024"),
                String.valueOf(Gs1Parser.normalizeHri("010404950049779410402004286\u001d112401281729010137352402775023")));
        check("non normalizza codici non GS1", Gs1Parser.normalizeHri("ART-001") == null && Gs1Parser.normalizeHri("https://www.notamix.it") == null, "");
        check("non normalizza codice GS1 incompleto (dati in coda non GS1)", Gs1Parser.normalizeHri("0101234567890128ABC") == null, "");

        // 16) modulo 10
        check("mod10 GTIN 0800024600685 -> 1", Gs1Parser.mod10CheckDigit("0800024600685") == 1, "");
        check("mod10 GTIN 0404950049779 -> 4", Gs1Parser.mod10CheckDigit("0404950049779") == 4, "");

        System.out.println("\nTest GS1/UDI: " + passed + " superati, " + failed + " falliti");
        if (failed > 0) System.exit(1);
    }
}
