package it.terad5100;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Motore di scansione "avanzato" usato dalla sezione Scanner avanzato: molto piu' sensibile del
 * decoder standard (BarcodeDecoder) per i codici che dobbiamo leggere (Data Matrix UDI/GS1, QR,
 * codici lineari).
 *
 * A ogni frame, dopo la lettura rapida su tutto il frame, esegue UNA strategia pesante a rotazione
 * (cosi' il preview resta fluido):
 *   0) ROI centrale (zona sensibile, 72%) ingrandita fino a 2x con interpolazione bilineare;
 *   1) contrasto + soglia adattiva locale (immagine integrale) sul ROI;
 *   2) raddrizzamento del ROI (2 angoli per volta fra +/-8, +/-16, +/-24 gradi), con contrasto;
 *   3) normalizzazione del contrasto (stiramento percentili 2%-98%) su tutto il frame;
 *   4) estrazione diretta (PURE_BARCODE) di Data Matrix / QR sul ROI;
 *   5) formati lenti/estesi (PDF417, MaxiCode, GS1 DataBar, Aztec) su tutto il frame;
 *   6) codici invertiti (se abilitati da VIDREV2) oppure seconda passata di soglia adattiva;
 *   7) raddrizzamento del ROI (altri 2 angoli).
 * Il primo risultato valido viene restituito con la strategia che lo ha trovato.
 */
final class SensitiveScanner {
    static final class Hit {
        final String text;
        final String format;
        final String strategy;

        Hit(String text, String format, String strategy) {
            this.text = text;
            this.format = format;
            this.strategy = strategy;
        }
    }

    private static final Set<String> SLOW_FORMATS = new HashSet<String>(Arrays.asList(
            "PDF_417", "MAXICODE", "RSS_14", "RSS_EXPANDED", "AZTEC"));
    private static final float[] ANGLES = {8f, -8f, 16f, -16f, 24f, -24f};

    private final MultiFormatReader fastReader = new MultiFormatReader();
    private final MultiFormatReader fullReader = new MultiFormatReader();
    private final MultiFormatReader pureReader = new MultiFormatReader();
    private final MultiFormatReader invReader = new MultiFormatReader();
    private final boolean hasFast;
    private final boolean hasPure;
    private final boolean allowInverted;

    private byte[] luma;
    private byte[] bufA;
    private byte[] bufB;
    private int[] integral;
    private int[] hist = new int[256];
    private int outW = 0;
    private int outH = 0;
    private int frameCounter = 0;
    private int stepCounter = 0;
    private int angleCounter = 0;
    private String lastStrategy = "";

    SensitiveScanner(List<String> formatNames, boolean allowInverted) {
        this.allowInverted = allowInverted;
        List<BarcodeFormat> all = new ArrayList<BarcodeFormat>();
        List<BarcodeFormat> fast = new ArrayList<BarcodeFormat>();
        if (formatNames != null) {
            for (String name : formatNames) {
                try {
                    BarcodeFormat f = BarcodeFormat.valueOf(name);
                    if (!all.contains(f)) all.add(f);
                    if (!SLOW_FORMATS.contains(name) && !fast.contains(f)) fast.add(f);
                } catch (Exception ignored) {
                    // formato sconosciuto: ignorato
                }
            }
        }
        if (!all.contains(BarcodeFormat.CODE_128)) {
            all.add(BarcodeFormat.CODE_128);
            if (!fast.contains(BarcodeFormat.CODE_128)) fast.add(BarcodeFormat.CODE_128);
        }
        hasFast = !fast.isEmpty();
        fastReader.setHints(buildHints(hasFast ? fast : all, false));
        fullReader.setHints(buildHints(all, false));
        invReader.setHints(buildHints(hasFast ? fast : all, true));
        List<BarcodeFormat> pureFormats = new ArrayList<BarcodeFormat>();
        if (all.contains(BarcodeFormat.DATA_MATRIX)) pureFormats.add(BarcodeFormat.DATA_MATRIX);
        if (all.contains(BarcodeFormat.QR_CODE)) pureFormats.add(BarcodeFormat.QR_CODE);
        hasPure = !pureFormats.isEmpty();
        if (hasPure) pureReader.setHints(buildPureHints(pureFormats));
    }

    private static Map<DecodeHintType, Object> buildHints(List<BarcodeFormat> formats, boolean alsoInverted) {
        Map<DecodeHintType, Object> h = new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        h.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        h.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        h.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        if (alsoInverted) h.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);
        return h;
    }

    private static Map<DecodeHintType, Object> buildPureHints(List<BarcodeFormat> formats) {
        Map<DecodeHintType, Object> h = new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        h.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        h.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        h.put(DecodeHintType.PURE_BARCODE, Boolean.TRUE);
        return h;
    }

    /** Strategia dell'ultimo tentativo (o di quello che ha trovato il codice). */
    String lastStrategy() {
        return lastStrategy;
    }

    /**
     * Analizza un frame NV21. rotateDir: 0 = nessuna rotazione, 1 = oraria 90, -1 = antioraria 90,
     * 2 = 180 gradi (stessa convenzione di BarcodeDecoder).
     */
    Hit decode(byte[] nv21, int width, int height, int rotateDir) {
        if (nv21 == null || width <= 0 || height <= 0) return null;
        prepareLuma(nv21, width, height, rotateDir);
        int w = outW;
        int h = outH;
        frameCounter++;

        // 1) lettura rapida su tutto il frame, a ogni frame
        Hit r = decodeRect(fastReader, luma, w, h, 0, 0, w, h, "ricerca rapida");
        if (r != null) return r;

        // 2) una strategia pesante a rotazione
        int step = stepCounter++ % 8;
        switch (step) {
            case 0:
                return roiUpscale(w, h);
            case 1:
                return roiThreshold(w, h);
            case 2:
                return roiDeskew(w, h, 2);
            case 3:
                return fullContrast(w, h);
            case 4:
                return roiPure(w, h);
            case 5:
                return fullSlow(w, h);
            case 6:
                return allowInverted ? roiInverted(w, h) : roiThreshold(w, h);
            default:
                return roiDeskew(w, h, 2);
        }
    }

    /* ==================== strategie ==================== */

    private Hit roiUpscale(int w, int h) {
        int rw = Math.round(w * 0.72f);
        int rh = Math.round(h * 0.72f);
        int rx = (w - rw) / 2;
        int ry = (h - rh) / 2;
        if (rw < 32 || rh < 32) return null;
        byte[] a = ensureA(rw * rh);
        copyRect(luma, w, rx, ry, rw, rh, a);
        float factor = Math.min(2f, 1400f / Math.max(rw, rh));
        if (factor < 1f) factor = 1f;
        int uw = Math.max(1, Math.round(rw * factor));
        int uh = Math.max(1, Math.round(rh * factor));
        byte[] b = ensureB(uw * uh);
        upscale(a, rw, rh, b, uw, uh);
        String label = "zona sensibile ingrandita " + String.format(Locale.ITALY, "%.1f", factor) + "×";
        return decodeRect(fastReader, b, uw, uh, 0, 0, uw, uh, label);
    }

    private Hit fullContrast(int w, int h) {
        byte[] a = ensureA(w * h);
        contrastStretch(luma, w, 0, 0, w, h, a);
        return decodeRect(fastReader, a, w, h, 0, 0, w, h, "contrasto normalizzato");
    }

    private Hit roiThreshold(int w, int h) {
        int rw = Math.round(w * 0.72f);
        int rh = Math.round(h * 0.72f);
        int rx = (w - rw) / 2;
        int ry = (h - rh) / 2;
        if (rw < 32 || rh < 32) return null;
        byte[] a = ensureA(rw * rh);
        contrastStretch(luma, w, rx, ry, rw, rh, a);
        byte[] b = ensureB(rw * rh);
        adaptiveThreshold(a, rw, rh, b);
        return decodeRect(fastReader, b, rw, rh, 0, 0, rw, rh, "contrasto + soglia adattiva");
    }

    private Hit roiDeskew(int w, int h, int attempts) {
        int rw = Math.round(w * 0.72f);
        int rh = Math.round(h * 0.72f);
        int rx = (w - rw) / 2;
        int ry = (h - rh) / 2;
        if (rw < 32 || rh < 32) return null;
        byte[] a = ensureA(rw * rh);
        contrastStretch(luma, w, rx, ry, rw, rh, a);
        byte[] b = ensureB(rw * rh);
        Hit hit = null;
        for (int i = 0; i < attempts; i++) {
            float angle = ANGLES[(angleCounter++) % ANGLES.length];
            rotateRoi(a, rw, rh, angle, b);
            String label = "raddrizzamento " + String.format(Locale.ITALY, "%+.0f", angle) + "°";
            hit = decodeRect(fastReader, b, rw, rh, 0, 0, rw, rh, label);
            if (hit != null) break;
        }
        return hit;
    }

    private Hit roiPure(int w, int h) {
        if (!hasPure) {
            return roiThreshold(w, h);
        }
        int rw = Math.round(w * 0.72f);
        int rh = Math.round(h * 0.72f);
        int rx = (w - rw) / 2;
        int ry = (h - rh) / 2;
        if (rw < 32 || rh < 32) return null;
        byte[] a = ensureA(rw * rh);
        contrastStretch(luma, w, rx, ry, rw, rh, a);
        return decodeRect(pureReader, a, rw, rh, 0, 0, rw, rh, "estrazione diretta PURE");
    }

    private Hit fullSlow(int w, int h) {
        return decodeRect(fullReader, luma, w, h, 0, 0, w, h, "formati estesi");
    }

    private Hit roiInverted(int w, int h) {
        int rw = Math.round(w * 0.72f);
        int rh = Math.round(h * 0.72f);
        int rx = (w - rw) / 2;
        int ry = (h - rh) / 2;
        if (rw < 32 || rh < 32) return null;
        return decodeRect(invReader, luma, w, h, rx, ry, rw, rh, "codici invertiti");
    }

    /* ==================== primitive ==================== */

    private Hit decodeRect(MultiFormatReader reader, byte[] y, int w, int h, int x0, int y0, int rw, int rh, String strategy) {
        lastStrategy = strategy;
        try {
            PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(y, w, h, x0, y0, rw, rh, false);
            BinaryBitmap bmp = new BinaryBitmap(new HybridBinarizer(src));
            Result res = reader.decodeWithState(bmp);
            if (res != null && res.getText() != null && !res.getText().trim().isEmpty()) {
                String fmt = res.getBarcodeFormat() != null ? res.getBarcodeFormat().name() : "UNKNOWN";
                return new Hit(res.getText(), fmt, strategy);
            }
        } catch (Exception ignored) {
            // non trovato con questa strategia
        } finally {
            reader.reset();
        }
        return null;
    }

    /** Estrae il piano Y del frame NV21 ruotandolo secondo rotateDir in un buffer riutilizzato. */
    private void prepareLuma(byte[] nv21, int W, int H, int rotateDir) {
        int size = W * H;
        if (luma == null || luma.length < size) luma = new byte[size];
        if (rotateDir == 0) {
            System.arraycopy(nv21, 0, luma, 0, size);
            outW = W;
            outH = H;
        } else if (rotateDir == 2) {
            for (int i = 0; i < size; i++) luma[i] = nv21[size - 1 - i];
            outW = W;
            outH = H;
        } else if (rotateDir == 1) {
            // oraria 90: w'=H, h'=W; luma[y'*H + x'] con y'=u, x'=H-1-v
            for (int v = 0; v < H; v++) {
                int srcRow = v * W;
                int destCol = H - 1 - v;
                for (int u = 0; u < W; u++) luma[u * H + destCol] = nv21[srcRow + u];
            }
            outW = H;
            outH = W;
        } else {
            // antioraria 90: y'=W-1-u, x'=v
            for (int v = 0; v < H; v++) {
                int srcRow = v * W;
                for (int u = 0; u < W; u++) luma[(W - 1 - u) * H + v] = nv21[srcRow + u];
            }
            outW = H;
            outH = W;
        }
    }

    private byte[] ensureA(int size) {
        if (bufA == null || bufA.length < size) bufA = new byte[size];
        return bufA;
    }

    private byte[] ensureB(int size) {
        if (bufB == null || bufB.length < size) bufB = new byte[size];
        return bufB;
    }

    private static void copyRect(byte[] src, int w, int x0, int y0, int rw, int rh, byte[] dst) {
        for (int y = 0; y < rh; y++) {
            System.arraycopy(src, (y0 + y) * w + x0, dst, y * rw, rw);
        }
    }

    /** Stiramento del contrasto sui percentili 2%-98% del rettangolo (x0,y0,rw,rh). */
    private void contrastStretch(byte[] src, int w, int x0, int y0, int rw, int rh, byte[] dst) {
        Arrays.fill(hist, 0);
        for (int y = 0; y < rh; y++) {
            int row = (y0 + y) * w + x0;
            for (int x = 0; x < rw; x++) hist[src[row + x] & 255]++;
        }
        int total = rw * rh;
        int loPct = Math.max(1, (int) (total * 0.02));
        int hiPct = Math.min(total, (int) (total * 0.98));
        int acc = 0;
        int lo = 0;
        int hi = 255;
        for (int i = 0; i < 256; i++) {
            acc += hist[i];
            if (acc >= loPct) {
                lo = i;
                break;
            }
        }
        acc = 0;
        for (int i = 0; i < 256; i++) {
            acc += hist[i];
            if (acc >= hiPct) {
                hi = i;
                break;
            }
        }
        if (hi - lo < 12) hi = Math.min(255, lo + 12);
        int range = hi - lo;
        int[] lut = new int[256];
        for (int i = 0; i < 256; i++) {
            int v = (i - lo) * 235 / range + 10;
            lut[i] = v < 0 ? 0 : (v > 255 ? 255 : v);
        }
        for (int y = 0; y < rh; y++) {
            int row = (y0 + y) * w + x0;
            int drow = y * rw;
            for (int x = 0; x < rw; x++) dst[drow + x] = (byte) lut[src[row + x] & 255];
        }
    }

    /** Soglia adattiva locale (media su finestra ~1/8 del lato, meno un piccolo offset) -> 0/255. */
    private void adaptiveThreshold(byte[] src, int w, int h, byte[] dst) {
        int stride = w + 1;
        int need = stride * (h + 1);
        if (integral == null || integral.length < need) integral = new int[need];
        Arrays.fill(integral, 0, stride, 0);
        for (int y = 0; y < h; y++) {
            int rowSum = 0;
            int base = (y + 1) * stride;
            integral[base] = 0;
            int srow = y * w;
            for (int x = 0; x < w; x++) {
                rowSum += src[srow + x] & 255;
                integral[base + x + 1] = integral[base - stride + x + 1] + rowSum;
            }
        }
        int win = Math.max(15, Math.min(w, h) / 8);
        int r = win / 2;
        int offset = 6;
        for (int y = 0; y < h; y++) {
            int y1 = Math.max(0, y - r);
            int y2 = Math.min(h - 1, y + r);
            int drow = y * w;
            int top = y1 * stride;
            int bottom = (y2 + 1) * stride;
            for (int x = 0; x < w; x++) {
                int x1 = Math.max(0, x - r);
                int x2 = Math.min(w - 1, x + r);
                int area = (x2 - x1 + 1) * (y2 - y1 + 1);
                int sum = integral[bottom + x2 + 1] - integral[top + x2 + 1]
                        - integral[bottom + x1] + integral[top + x1];
                int mean = sum / area;
                dst[drow + x] = (byte) (((src[drow + x] & 255) < mean - offset) ? 15 : 240);
            }
        }
    }

    /** Ingrandisce (bilineare) src sw x sh in dst dw x dh. */
    private static void upscale(byte[] src, int sw, int sh, byte[] dst, int dw, int dh) {
        for (int y = 0; y < dh; y++) {
            float sy = (y + 0.5f) * sh / dh - 0.5f;
            int y0 = (int) Math.floor(sy);
            float fy = sy - y0;
            int ya = Math.max(0, Math.min(sh - 1, y0));
            int yb = Math.max(0, Math.min(sh - 1, y0 + 1));
            int drow = y * dw;
            int rowA = ya * sw;
            int rowB = yb * sw;
            for (int x = 0; x < dw; x++) {
                float sx = (x + 0.5f) * sw / dw - 0.5f;
                int x0 = (int) Math.floor(sx);
                float fx = sx - x0;
                int xa = Math.max(0, Math.min(sw - 1, x0));
                int xb = Math.max(0, Math.min(sw - 1, x0 + 1));
                float v = (src[rowA + xa] & 255) * (1 - fx) * (1 - fy) + (src[rowA + xb] & 255) * fx * (1 - fy)
                        + (src[rowB + xa] & 255) * (1 - fx) * fy + (src[rowB + xb] & 255) * fx * fy;
                dst[drow + x] = (byte) Math.round(v);
            }
        }
    }

    /** Ruota di deg gradi (positivo = orario) l'immagine w x h con bordo grigio 128. */
    private static void rotateRoi(byte[] src, int w, int h, float deg, byte[] dst) {
        double rad = Math.toRadians(deg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double cx = w / 2.0;
        double cy = h / 2.0;
        for (int y = 0; y < h; y++) {
            int drow = y * w;
            double dy = y - cy;
            for (int x = 0; x < w; x++) {
                double dx = x - cx;
                double sx = cos * dx + sin * dy + cx;
                double sy = -sin * dx + cos * dy + cy;
                int ix = (int) Math.floor(sx);
                int iy = (int) Math.floor(sy);
                int val;
                if (ix < 0 || iy < 0 || ix + 1 >= w || iy + 1 >= h) {
                    val = 128;
                } else {
                    double fx = sx - ix;
                    double fy = sy - iy;
                    int i00 = iy * w + ix;
                    int i10 = i00 + w;
                    double v = (src[i00] & 255) * (1 - fx) * (1 - fy) + (src[i00 + 1] & 255) * fx * (1 - fy)
                            + (src[i10] & 255) * (1 - fx) * fy + (src[i10 + 1] & 255) * fx * fy;
                    val = (int) Math.round(v);
                    if (val < 0) val = 0;
                    else if (val > 255) val = 255;
                }
                dst[drow + x] = (byte) val;
            }
        }
    }
}
