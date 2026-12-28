package it.terad5100;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import it.terad5100.core.Settings;
import it.terad5100.core.TeraEngine;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Test JVM della pipeline fotocamera -> BarcodeDecoder (ZXing) con codici 2D reali generati al volo:
 * Data Matrix GS1 (come i codici UDI dei dispositivi medici), QR GS1, rotazione del frame NV21 e
 * rispetto delle simbologie abilitate nell'emulatore.
 *
 * Uso: java -cp build/classes;android/libs/core-3.5.3.jar DecoderTest
 */
public final class DecoderTest {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean cond, String detail) {
        if (cond) { passed++; System.out.println("OK   " + name); }
        else { failed++; System.out.println("FAIL " + name + (detail == null ? "" : " — " + detail)); }
    }

    private static BitMatrix encode(String text, BarcodeFormat fmt, boolean gs1) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<EncodeHintType, Object>(EncodeHintType.class);
        if (gs1) hints.put(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
        hints.put(EncodeHintType.MARGIN, 2);
        return new MultiFormatWriter().encode(text, fmt, 0, 0, hints);
    }

    /** BitMatrix -> frame NV21 (luminanza Y, UV a 128) scalato con bordo bianco. */
    private static byte[] toNv21(BitMatrix m, int scale, int margin) {
        int w = (m.getWidth() + margin * 2) * scale;
        int h = (m.getHeight() + margin * 2) * scale;
        byte[] nv = new byte[w * h * 3 / 2];
        java.util.Arrays.fill(nv, 0, w * h, (byte) 255);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int mx = x / scale - margin;
                int my = y / scale - margin;
                boolean dark = mx >= 0 && my >= 0 && mx < m.getWidth() && my < m.getHeight() && m.get(mx, my);
                nv[y * w + x] = (byte) (dark ? 20 : 235);
            }
        }
        for (int i = w * h; i < nv.length; i++) nv[i] = (byte) 128;
        return nv;
    }

    /**
     * Dato l'immagine "dritta" U (uw x uh), costruisce il frame F (larghezza=uh, altezza=uw) che
     * BarcodeDecoder.decodeNv21(..., rotateDir = 1) riporta a U (rotazione oraria di 90 gradi).
     */
    private static byte[] frameNeedingCwRotation(byte[] upright, int uw, int uh) {
        int fw = uh, fh = uw;
        byte[] f = new byte[fw * fh * 3 / 2];
        for (int yy = 0; yy < fh; yy++) {
            for (int xx = 0; xx < fw; xx++) {
                // F[yy][xx] = U[xx][uw-1-yy]  (con U di larghezza uw e altezza uh)
                f[yy * fw + xx] = upright[xx * uw + (uw - 1 - yy)];
            }
        }
        for (int i = fw * fh; i < f.length; i++) f[i] = (byte) 128;
        return f;
    }

    /**
     * Frame NV21 (W x H) con il codice ruotato di deg gradi (orario) su sfondo bianco; se blue=true
     * i moduli hanno luminanza ~75 (blu stampato) invece di 20 (nero).
     */
    private static byte[] tiltedFrame(BitMatrix m, int scale, int margin, int W, int H, double deg, boolean blue) {
        int cw = (m.getWidth() + margin * 2) * scale;
        int ch = (m.getHeight() + margin * 2) * scale;
        byte[] src = new byte[cw * ch];
        java.util.Arrays.fill(src, (byte) 235);
        byte dark = (byte) (blue ? 75 : 20);
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int mx = x / scale - margin;
                int my = y / scale - margin;
                if (mx >= 0 && my >= 0 && mx < m.getWidth() && my < m.getHeight() && m.get(mx, my)) src[y * cw + x] = dark;
            }
        }
        byte[] nv = new byte[W * H * 3 / 2];
        java.util.Arrays.fill(nv, 0, W * H, (byte) 225);
        java.util.Arrays.fill(nv, W * H, nv.length, (byte) 128);
        double rad = Math.toRadians(deg);
        double cos = Math.cos(rad), sin = Math.sin(rad);
        double sc = Math.min(W * 0.5 / cw, H * 0.5 / ch);
        double cx = W / 2.0, cy = H / 2.0;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                double dx = x - cx, dy = y - cy;
                double rx = (cos * dx + sin * dy) / sc + cw / 2.0;
                double ry = (-sin * dx + cos * dy) / sc + ch / 2.0;
                int x0 = (int) Math.floor(rx), y0 = (int) Math.floor(ry);
                if (x0 < 0 || y0 < 0 || x0 + 1 >= cw || y0 + 1 >= ch) continue;
                double fx = rx - x0, fy = ry - y0;
                int i00 = y0 * cw + x0, i10 = i00 + cw;
                double v = (src[i00] & 255) * (1 - fx) * (1 - fy) + (src[i00 + 1] & 255) * fx * (1 - fy)
                        + (src[i10] & 255) * (1 - fx) * fy + (src[i10 + 1] & 255) * fx * fy;
                nv[y * W + x] = (byte) Math.max(0, Math.min(255, (int) Math.round(v)));
            }
        }
        return nv;
    }

    /**
     * Frame NV21 difficile: codice piccolo (frazione frac della larghezza), inclinato di deg gradi,
     * contrasto ridotto (moduli dark su fondo light) e illuminazione non uniforme (gradiente).
     */
    private static byte[] hardFrame(BitMatrix m, int W, int H, double frac, double deg, int dark, int light) {
        int scale = 6, margin = 4;
        int cw = (m.getWidth() + margin * 2) * scale;
        int ch = (m.getHeight() + margin * 2) * scale;
        byte[] src = new byte[cw * ch];
        java.util.Arrays.fill(src, (byte) light);
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int mx = x / scale - margin;
                int my = y / scale - margin;
                if (mx >= 0 && my >= 0 && mx < m.getWidth() && my < m.getHeight() && m.get(mx, my)) src[y * cw + x] = (byte) dark;
            }
        }
        byte[] nv = new byte[W * H * 3 / 2];
        java.util.Arrays.fill(nv, W * H, nv.length, (byte) 128);
        double rad = Math.toRadians(deg), cos = Math.cos(rad), sin = Math.sin(rad);
        double sc = (W * frac) / cw;
        double cx = W / 2.0, cy = H / 2.0;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                double dx = x - cx, dy = y - cy;
                double rx = (cos * dx + sin * dy) / sc + cw / 2.0;
                double ry = (-sin * dx + cos * dy) / sc + ch / 2.0;
                int x0 = (int) Math.floor(rx), y0 = (int) Math.floor(ry);
                double v;
                if (x0 < 0 || y0 < 0 || x0 + 1 >= cw || y0 + 1 >= ch) {
                    v = light * 0.9;
                } else {
                    double fx = rx - x0, fy = ry - y0;
                    int i00 = y0 * cw + x0, i10 = i00 + cw;
                    v = (src[i00] & 255) * (1 - fx) * (1 - fy) + (src[i00 + 1] & 255) * fx * (1 - fy)
                            + (src[i10] & 255) * (1 - fx) * fy + (src[i10 + 1] & 255) * fx * fy;
                }
                // illuminazione non uniforme: piu' chiara a sinistra, piu' scura a destra
                double lightFactor = 1.05 - 0.25 * ((double) x / W);
                int px = (int) Math.round(v * lightFactor);
                nv[y * W + x] = (byte) Math.max(0, Math.min(255, px));
            }
        }
        return nv;
    }

    private static String vis(String s) {
        return TeraEngine.escapeVisible(s);
    }

    public static void main(String[] args) throws Exception {
        Settings def = new Settings();
        List<String> fmts = TeraEngine.enabledZxingFormats(def);
        check("default: Data Matrix abilitato nelle simbologie", def.sym("datamatrix"), "sym.datamatrix=" + def.sym("datamatrix"));
        check("default: DATA_MATRIX tra i formati ZXing tentati", fmts.contains("DATA_MATRIX"), fmts.toString());
        check("default: QR_CODE tra i formati ZXing tentati", fmts.contains("QR_CODE"), fmts.toString());

        // ---- Data Matrix GS1 come sui dispositivi medici (HeartStart / B.Braun) ----
        String dmText = "01084392300310317281008102604080952";
        BitMatrix dm = encode(dmText, BarcodeFormat.DATA_MATRIX, true);
        byte[] dmNv = toNv21(dm, 6, 6);
        int dmW = (dm.getWidth() + 12) * 6, dmH = (dm.getHeight() + 12) * 6;
        BarcodeDecoder dec = new BarcodeDecoder(fmts, false);
        BarcodeDecoder.Decoded r = dec.decodeNv21(dmNv, dmW, dmH, 0);
        check("Data Matrix GS1 (diritta) decodificata", r != null && r.text.equals(dmText), r == null ? "null" : (r.format + " [" + vis(r.text) + "]"));
        if (r != null) check("Data Matrix: formato DATA_MATRIX", "DATA_MATRIX".equals(r.format), r.format);

        // frame ruotato: la fotocamera in portrait consegna il frame da ruotare di 90 gradi
        byte[] rotatedFrame = frameNeedingCwRotation(dmNv, dmW, dmH);
        BarcodeDecoder.Decoded r2 = new BarcodeDecoder(fmts, false).decodeNv21(rotatedFrame, dmH, dmW, 1);
        check("Data Matrix GS1 con frame ruotato (rotateDir=1)", r2 != null && r2.text.equals(dmText), r2 == null ? "null" : vis(r2.text));
        BarcodeDecoder.Decoded r3 = new BarcodeDecoder(fmts, false).decodeNv21(rotatedFrame, dmH, dmW, 0);
        check("Data Matrix con frame ruotato e dir=0 comunque letto (simbolo 2D orientabile)", r3 != null && r3.text.equals(dmText), r3 == null ? "null" : vis(r3.text));

        // Data Matrix disabilitato (66B790): il lettore non deve decodificarlo
        Settings noDm = new Settings();
        noDm.set("sym.datamatrix", "false");
        List<String> fmtsNoDm = TeraEngine.enabledZxingFormats(noDm);
        check("Data Matrix off: DATA_MATRIX non tra i formati", !fmtsNoDm.contains("DATA_MATRIX"), fmtsNoDm.toString());
        BarcodeDecoder.Decoded r4 = new BarcodeDecoder(fmtsNoDm, false).decodeNv21(dmNv, dmW, dmH, 0);
        check("Data Matrix off: codice ignorato", r4 == null, r4 == null ? "" : vis(r4.text));

        // Data Matrix con GS (separatore FNC1 tra AI a lunghezza variabile)
        String dmGs = "010404950049779410" + "402004286" + "\u001d" + "17290101";
        BitMatrix dm2 = encode(dmGs, BarcodeFormat.DATA_MATRIX, true);
        byte[] dm2Nv = toNv21(dm2, 6, 6);
        int dm2W = (dm2.getWidth() + 12) * 6, dm2H = (dm2.getHeight() + 12) * 6;
        BarcodeDecoder.Decoded r5 = new BarcodeDecoder(fmts, false).decodeNv21(dm2Nv, dm2W, dm2H, 0);
        check("Data Matrix GS1 con separatore GS", r5 != null && r5.text.equals(dmGs), r5 == null ? "null" : vis(r5.text));

        // ---- QR Code GS1 (etichetta panno chirurgico) ----
        String qrGs = "010404950049779410402004286\u001d112401281729010137352402775023";
        BitMatrix qr = encode(qrGs, BarcodeFormat.QR_CODE, true);
        byte[] qrNv = toNv21(qr, 6, 6);
        int qrW = (qr.getWidth() + 12) * 6, qrH = (qr.getHeight() + 12) * 6;
        BarcodeDecoder.Decoded q1 = new BarcodeDecoder(fmts, false).decodeNv21(qrNv, qrW, qrH, 0);
        check("QR GS1 (diritto) decodificato", q1 != null && q1.text.equals(qrGs), q1 == null ? "null" : (q1.format + " [" + vis(q1.text) + "]"));
        if (q1 != null) check("QR: formato QR_CODE", "QR_CODE".equals(q1.format), q1.format);
        byte[] qrRot = frameNeedingCwRotation(qrNv, qrW, qrH);
        BarcodeDecoder.Decoded q2 = new BarcodeDecoder(fmts, false).decodeNv21(qrRot, qrH, qrW, 1);
        check("QR GS1 con frame ruotato (rotateDir=1)", q2 != null && q2.text.equals(qrGs), q2 == null ? "null" : vis(q2.text));
        // anche senza rotazione (dir=0) un QR viene letto (simbolo 2D orientabile)
        BarcodeDecoder.Decoded q3 = new BarcodeDecoder(fmts, false).decodeNv21(qrRot, qrH, qrW, 0);
        check("QR GS1 con frame ruotato e dir=0 comunque letto", q3 != null && q3.text.equals(qrGs), q3 == null ? "null" : vis(q3.text));

        // ---- Punti del codice (per il riquadro verde di aggancio sul mirino) ----
        check("QR: ResultPoint forniti (almeno 3 finder pattern -> >= 6 coordinate)",
                q1 != null && q1.framePoints != null && q1.framePoints.length >= 6 && q1.framePoints.length % 2 == 0,
                q1 == null || q1.framePoints == null ? "null" : ("len=" + q1.framePoints.length));
        boolean inRange = q1 != null && q1.framePoints != null && q1.framePoints.length > 0;
        if (inRange) {
            for (float v : q1.framePoints) if (v < 0f || v > 1f) inRange = false;
        }
        check("QR: punti normalizzati nel frame in [0,1]", inRange, "");
        boolean frameOk = false;
        if (q1 != null && q1.framePoints != null && q2 != null && q2.framePoints != null
                && q1.framePoints.length == q2.framePoints.length) {
            frameOk = true;
            for (int i = 0; i + 1 < q1.framePoints.length; i += 2) {
                // frame ruotato (dir=1) riportato in coordinate upright: nx = 1 - fv, ny = fu
                float nx = 1f - q2.framePoints[i + 1];
                float ny = q2.framePoints[i];
                if (Math.abs(nx - q1.framePoints[i]) > 0.03f || Math.abs(ny - q1.framePoints[i + 1]) > 0.03f) frameOk = false;
            }
        }
        check("QR ruotato: framePoints riportati al frame originale coincidono con quelli diritti", frameOk, "");

        // ---- Data Matrix UDI della foto: blu su bianco, anche inclinato ----
        String udiText = "010800024600685110250241\u001d17300331";
        BitMatrix udi = encode(udiText, BarcodeFormat.DATA_MATRIX, true);
        byte[] udiBlue = tiltedFrame(udi, 8, 6, 720, 960, 0, true);
        BarcodeDecoder.Decoded u0 = new BarcodeDecoder(fmts, false).decodeNv21(udiBlue, 720, 960, 0);
        check("Data Matrix UDI blu su bianco (come la foto) letto", u0 != null && u0.text.equals(udiText), u0 == null ? "null" : vis(u0.text));
        if (u0 != null) check("Data Matrix UDI blu: formato DATA_MATRIX", "DATA_MATRIX".equals(u0.format), u0.format);
        for (double tilt : new double[]{-15, 15, 24}) {
            byte[] udiTilt = tiltedFrame(udi, 8, 6, 720, 960, tilt, true);
            BarcodeDecoder decT = new BarcodeDecoder(fmts, false);
            BarcodeDecoder.Decoded t = null;
            for (int attempt = 0; attempt < 36 && t == null; attempt++) {
                t = decT.decodeNv21(udiTilt, 720, 960, 0);
            }
            check("Data Matrix UDI blu inclinato di " + ((int) tilt) + "° letto (raddrizzamento automatico)",
                    t != null && t.text.equals(udiText), t == null ? "null" : vis(t.text));
        }

        // ---- Sezione Scanner avanzato: SensitiveScanner su casi difficili ----
        byte[] hardDm = hardFrame(udi, 960, 720, 0.22, 18, 120, 185);
        SensitiveScanner adv = new SensitiveScanner(fmts, false);
        SensitiveScanner.Hit h = null;
        for (int i = 0; i < 24 && h == null; i++) h = adv.decode(hardDm, 960, 720, 0);
        check("Scanner avanzato: Data Matrix UDI blu piccolo (22%), inclinato 18°, poco contrasto",
                h != null && h.text.equals(udiText), h == null ? "null" : (h.format + " · " + h.strategy + " [" + vis(h.text) + "]"));
        if (h != null) check("Scanner avanzato: formato DATA_MATRIX", "DATA_MATRIX".equals(h.format), h.format);

        byte[] hardQr = hardFrame(qr, 960, 720, 0.20, 14, 110, 190);
        SensitiveScanner advQr = new SensitiveScanner(fmts, false);
        SensitiveScanner.Hit hq = null;
        for (int i = 0; i < 24 && hq == null; i++) hq = advQr.decode(hardQr, 960, 720, 0);
        check("Scanner avanzato: QR piccolo (20%), inclinato 14°, poco contrasto",
                hq != null && hq.text.equals(qrGs), hq == null ? "null" : (hq.format + " · " + hq.strategy + " [" + vis(hq.text) + "]"));

        // frame NV21 ruotato (portrait): lo scanner avanzato deve gestire la rotazione come il decoder standard
        byte[] hardDmRot = frameNeedingCwRotation(hardDm, 960, 720); // dimensioni 720x960
        SensitiveScanner advRot = new SensitiveScanner(fmts, false);
        SensitiveScanner.Hit hr = null;
        for (int i = 0; i < 18 && hr == null; i++) hr = advRot.decode(hardDmRot, 720, 960, 1);
        check("Scanner avanzato: frame ruotato (rotateDir=1) letto", hr != null && hr.text.equals(udiText),
                hr == null ? "null" : (hr.strategy + " [" + vis(hr.text) + "]"));

        // ---- Elaborazione nel motore: uscita verso il PC del Data Matrix ----
        TeraEngine eng = new TeraEngine();
        TeraEngine.Outcome o = eng.process(new TeraEngine.Input(dmText, "DATA_MATRIX", System.currentTimeMillis()));
        check("Motore: Data Matrix in tempo reale -> in attesa di ack", o.awaitingAck && "data".equals(o.kind), o.status + " " + o.message);
        check("Motore: wire = codice + terminatore LF&CR", (dmText + "\r\n").equals(o.wire), vis(o.wire));
        TeraEngine.Outcome o2 = eng.process(new TeraEngine.Input(qrGs, "QR_CODE", System.currentTimeMillis()));
        String qrWire = qrGs.replace("\u001d", "");
        // Nessuna normalizzazione/riordino: il codice trasmesso e' quello letto con i soli settaggi del
        // manuale (Sostituzione GS Off toglie il GS; il terminatore dipende dall'impostazione, qui LF&CR)
        check("Motore: QR trasmesso senza GS, ordine originale", o2.awaitingAck && (qrWire + "\r\n").equals(o2.wire), vis(o2.wire));
        eng.settings.set("gs", "true");
        TeraEngine.Outcome o3 = eng.process(new TeraEngine.Input(qrGs, "QR_CODE", System.currentTimeMillis()));
        check("Motore: QR con Sostituzione GS On mantiene il GS", o3.awaitingAck && (qrGs + "\r\n").equals(o3.wire), vis(o3.wire));

        System.out.println("\nTest decoder: " + passed + " superati, " + failed + " falliti");
        if (failed > 0) System.exit(1);
    }
}
