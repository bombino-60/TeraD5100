package it.terad5100;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.ResultPoint;
import com.google.zxing.common.HybridBinarizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decodifica frame NV21 della fotocamera con ZXing usando solo le simbologie abilitate
 * nell'emulatore (piu' Code 128, sempre tentato per i codici di configurazione del manuale).
 *
 * - La rotazione del frame e' indicata dal chiamante (0, 1 = orario 90, -1 = antiorario 90, 2 = 180):
 *   ScanActivity la calcola dall'orientamento della fotocamera rispetto al display e prova
 *   ciclicamente anche le altre rotazioni come ripiego.
 * - I formati "lenti" (PDF417, MaxiCode, GS1 DataBar) sono tentati ogni 3 frame per non rallentare
 *   la lettura dei codici piu' comuni sui dispositivi meno recenti.
 * - La lettura di codici invertiti (chiaro su scuro) e' attiva solo se l'emulatore e' impostato su
 *   "Video all'indietro: sia regolare che inverso" (VIDREV2).
 */
final class BarcodeDecoder {
    static final class Decoded {
        final String text;
        final String format;
        /**
         * Punti del codice (finder pattern / estremi) in coordinate normalizzate del frame
         * ORIGINALE della fotocamera: coppie (u/W, v/H). Null se ZXing non li fornisce.
         */
        float[] framePoints;
        float[] rawPoints;
        boolean deskewed;
        float deskewAngle;

        Decoded(String text, String format) {
            this.text = text;
            this.format = format;
        }
    }

    private static final Set<String> SLOW_FORMATS = new HashSet<String>(Arrays.asList(
            "PDF_417", "MAXICODE", "RSS_14", "RSS_EXPANDED", "AZTEC"));

    private final MultiFormatReader fastReader = new MultiFormatReader();
    private final MultiFormatReader fullReader = new MultiFormatReader();
    private final MultiFormatReader dmReader = new MultiFormatReader();
    private final boolean hasFastFormats;
    private final boolean allowInverted;
    private final boolean dataMatrixEnabled;
    private byte[] rotated;
    private byte[] deskewBuf;
    private int frameCounter = 0;
    private int deskewCounter = 0;
    /**
     * Angoli di raddrizzamento (gradi, positivo = orario) provati a rotazione sul frame quando il
     * Data Matrix non viene rilevato: ZXing fatica con simboli inclinati di oltre ~10 gradi.
     */
    private static final float[] DESKEW_ANGLES = {10f, -10f, 20f, -20f, 14f, -14f, 28f, -28f};

    BarcodeDecoder(List<String> formatNames, boolean allowInverted) {
        this.allowInverted = allowInverted;
        List<BarcodeFormat> all = new ArrayList<BarcodeFormat>();
        List<BarcodeFormat> fast = new ArrayList<BarcodeFormat>();
        for (String name : formatNames) {
            try {
                BarcodeFormat f = BarcodeFormat.valueOf(name);
                if (!all.contains(f)) all.add(f);
                if (!SLOW_FORMATS.contains(name) && !fast.contains(f)) fast.add(f);
            } catch (Exception ignored) {
                // formato sconosciuto: ignorato
            }
        }
        if (!all.contains(BarcodeFormat.CODE_128)) {
            all.add(BarcodeFormat.CODE_128);
            if (!fast.contains(BarcodeFormat.CODE_128)) fast.add(BarcodeFormat.CODE_128);
        }
        hasFastFormats = !fast.isEmpty();
        dataMatrixEnabled = all.contains(BarcodeFormat.DATA_MATRIX);
        fullReader.setHints(buildHints(all, allowInverted));
        fastReader.setHints(buildHints(hasFastFormats ? fast : all, allowInverted));
        if (dataMatrixEnabled) {
            List<BarcodeFormat> dm = new ArrayList<BarcodeFormat>();
            dm.add(BarcodeFormat.DATA_MATRIX);
            dmReader.setHints(buildHints(dm, allowInverted));
        }
    }

    private static Map<DecodeHintType, Object> buildHints(List<BarcodeFormat> formats, boolean alsoInverted) {
        Map<DecodeHintType, Object> hints = new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        if (alsoInverted) hints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        return hints;
    }

    /**
     * @param rotateDir 0 = nessuna rotazione, 1 = oraria 90, -1 = antioraria 90, 2 = 180 gradi
     */
    Decoded decodeNv21(byte[] nv21, int width, int height, int rotateDir) {
        if (nv21 == null || width <= 0 || height <= 0) return null;
        byte[] y;
        int w;
        int h;
        if (rotateDir == 1 || rotateDir == -1) {
            int size = width * height;
            if (rotated == null || rotated.length < size) rotated = new byte[size];
            w = height;
            h = width;
            if (rotateDir == 1) {
                // rotazione oraria 90 gradi
                for (int yy = 0; yy < height; yy++) {
                    int srcRow = yy * width;
                    int destCol = height - 1 - yy;
                    for (int xx = 0; xx < width; xx++) {
                        rotated[xx * height + destCol] = nv21[srcRow + xx];
                    }
                }
            } else {
                // rotazione antioraria 90 gradi
                for (int yy = 0; yy < height; yy++) {
                    int srcRow = yy * width;
                    for (int xx = 0; xx < width; xx++) {
                        rotated[(width - 1 - xx) * height + yy] = nv21[srcRow + xx];
                    }
                }
            }
            y = rotated;
        } else if (rotateDir == 2) {
            int size = width * height;
            if (rotated == null || rotated.length < size) rotated = new byte[size];
            for (int i = 0; i < size; i++) rotated[i] = nv21[size - 1 - i];
            y = rotated;
            w = width;
            h = height;
        } else {
            y = nv21;
            w = width;
            h = height;
        }
        frameCounter++;
        try {
            PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(y, w, h, 0, 0, w, h, false);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            Decoded decoded = tryDecode(fastReader, bitmap);
            if (decoded == null && (frameCounter % 3 == 0 || !hasFastFormats)) {
                decoded = tryDecode(fullReader, bitmap);
            }
            // Data Matrix inclinato: ZXing a volte non lo rileva; si raddrizza il frame di qualche
            // grado (un angolo diverso a ogni tentativo, solo lettura Data Matrix) e si riprova.
            if (decoded == null && dataMatrixEnabled && frameCounter % 3 == 0) {
                float angle = DESKEW_ANGLES[(deskewCounter++) % DESKEW_ANGLES.length];
                byte[] upright = rotateLuma(y, w, h, angle);
                PlanarYUVLuminanceSource src2 = new PlanarYUVLuminanceSource(upright, w, h, 0, 0, w, h, false);
                BinaryBitmap bmp2 = new BinaryBitmap(new HybridBinarizer(src2));
                decoded = tryDecode(dmReader, bmp2);
                if (decoded != null) {
                    decoded.deskewed = true;
                    decoded.deskewAngle = angle;
                }
            }
            if (decoded != null) {
                float[] pts = decoded.rawPoints;
                if (pts != null && decoded.deskewed) pts = unrotatePoints(pts, w, h, decoded.deskewAngle);
                if (pts != null) decoded.framePoints = toFrameNormalized(pts, width, height, rotateDir);
            }
            return decoded;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Ruota di `deg` gradi (positivo = orario) la sola luminanza w x h con interpolazione bilineare;
     * il bordo fuori immagine diventa grigio 128. Usa un buffer riutilizzato (deskewBuf).
     */
    private byte[] rotateLuma(byte[] y, int w, int h, float deg) {
        int size = w * h;
        if (deskewBuf == null || deskewBuf.length < size) deskewBuf = new byte[size];
        byte[] out = deskewBuf;
        double rad = Math.toRadians(deg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double cx = w / 2.0;
        double cy = h / 2.0;
        for (int yy = 0; yy < h; yy++) {
            int row = yy * w;
            double dy = yy - cy;
            for (int xx = 0; xx < w; xx++) {
                double dx = xx - cx;
                double sx = cos * dx + sin * dy + cx;
                double sy = -sin * dx + cos * dy + cy;
                int x0 = (int) Math.floor(sx);
                int y0 = (int) Math.floor(sy);
                int val;
                if (x0 < 0 || y0 < 0 || x0 + 1 >= w || y0 + 1 >= h) {
                    val = 128;
                } else {
                    double fx = sx - x0;
                    double fy = sy - y0;
                    int i00 = y0 * w + x0;
                    int i10 = i00 + w;
                    double v = (y[i00] & 255) * (1 - fx) * (1 - fy) + (y[i00 + 1] & 255) * fx * (1 - fy)
                            + (y[i10] & 255) * (1 - fx) * fy + (y[i10 + 1] & 255) * fx * fy;
                    val = (int) Math.round(v);
                    if (val < 0) val = 0;
                    else if (val > 255) val = 255;
                }
                out[row + xx] = (byte) val;
            }
        }
        return out;
    }

    /** Riporta i punti trovati sul frame raddrizzato (rotazione di deg gradi) al frame di partenza. */
    private static float[] unrotatePoints(float[] p, int w, int h, float deg) {
        double rad = Math.toRadians(deg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double cx = w / 2.0;
        double cy = h / 2.0;
        float[] out = new float[p.length];
        for (int i = 0; i + 1 < p.length; i += 2) {
            double dx = p[i] - cx;
            double dy = p[i + 1] - cy;
            out[i] = (float) (cx + cos * dx + sin * dy);
            out[i + 1] = (float) (cy - sin * dx + cos * dy);
        }
        return out;
    }

    /**
     * Riporta i punti dalla bitmap ruotata (x,y) al frame originale della fotocamera (u,v) e li
     * normalizza in [0,1] su W e H, cosi' MainActivity puo' disegnarli sopra il preview.
     * dir: 0 = nessuna, 1 = oraria 90, -1 = antioraria 90, 2 = 180 (come in decodeNv21).
     */
    private static float[] toFrameNormalized(float[] p, int W, int H, int dir) {
        if (p == null || p.length < 4) return null;
        float[] out = new float[p.length];
        for (int i = 0; i + 1 < p.length; i += 2) {
            float x = p[i];
            float y = p[i + 1];
            float u;
            float v;
            switch (dir) {
                case 1:
                    u = y;
                    v = (H - 1) - x;
                    break;
                case -1:
                    u = (W - 1) - y;
                    v = x;
                    break;
                case 2:
                    u = (W - 1) - x;
                    v = (H - 1) - y;
                    break;
                default:
                    u = x;
                    v = y;
                    break;
            }
            out[i] = Math.max(0f, Math.min(1f, u / W));
            out[i + 1] = Math.max(0f, Math.min(1f, v / H));
        }
        return out;
    }

    private static Decoded tryDecode(MultiFormatReader reader, BinaryBitmap bitmap) {
        try {
            Result result = reader.decodeWithState(bitmap);
            if (result == null || result.getText() == null) return null;
            String format = result.getBarcodeFormat() != null ? result.getBarcodeFormat().name() : "UNKNOWN";
            Decoded d = new Decoded(result.getText(), format);
            ResultPoint[] pts = result.getResultPoints();
            if (pts != null && pts.length > 0) {
                float[] raw = new float[pts.length * 2];
                int n = 0;
                for (ResultPoint rp : pts) {
                    if (rp == null) continue;
                    raw[n++] = rp.getX();
                    raw[n++] = rp.getY();
                }
                if (n >= 4) d.rawPoints = java.util.Arrays.copyOf(raw, n);
            }
            return d;
        } catch (Exception e) {
            // NotFoundException o errore di lettura: si riprova al frame successivo.
            return null;
        } finally {
            reader.reset();
        }
    }
}
