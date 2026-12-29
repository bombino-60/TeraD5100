package it.terad5100;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import it.terad5100.core.Gs1Parser;

/** Codifica del frame fotocamera in JPEG e nome file ricavato dal codice rilevato. */
final class PhotoEncoder {
    private PhotoEncoder() {
    }

    /** Converte il frame NV21 del preview in JPEG (ruotato come il preview, max 1280 px) come data URL. */
    static String encodePreviewFrameJpeg(byte[] nv21, int w, int h, int rotation) throws IOException {
        YuvImage yuv = new YuvImage(nv21, ImageFormat.NV21, w, h, null);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        if (!yuv.compressToJpeg(new Rect(0, 0, w, h), 85, raw)) {
            throw new IOException("codifica anteprima non riuscita");
        }
        byte[] jpeg0 = raw.toByteArray();
        Bitmap bmp = BitmapFactory.decodeByteArray(jpeg0, 0, jpeg0.length);
        if (bmp == null) throw new IOException("immagine non valida");
        int rot = ((rotation % 360) + 360) % 360;
        if (rot != 0) {
            Matrix m = new Matrix();
            m.postRotate(rot);
            Bitmap rb = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (rb != bmp) {
                bmp.recycle();
                bmp = rb;
            }
        }
        int maxSide = Math.max(bmp.getWidth(), bmp.getHeight());
        if (maxSide > 1280) {
            float scale = 1280f / maxSide;
            Bitmap sb = Bitmap.createScaledBitmap(bmp,
                    Math.max(1, Math.round(bmp.getWidth() * scale)),
                    Math.max(1, Math.round(bmp.getHeight() * scale)), true);
            if (sb != bmp) {
                bmp.recycle();
                bmp = sb;
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)) {
            bmp.recycle();
            throw new IOException("compressione JPEG non riuscita");
        }
        bmp.recycle();
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    /** Nome file .jpg ricavato dal codice rilevato (GTIN GS1 se presente, altrimenti il codice letto). */
    static String fileNameForCode(String rawCode) {
        String raw = rawCode == null ? "" : rawCode;
        String base = "";
        try {
            Gs1Parser.Result parsed = Gs1Parser.parse(raw);
            if (parsed.gtin != null && !parsed.gtin.trim().isEmpty()) base = parsed.gtin.trim();
        } catch (Exception ignored) {
        }
        if (base.isEmpty()) base = raw.replace("\u001d", "");
        base = base.trim().replaceAll("[^A-Za-z0-9._-]+", "_").replaceAll("^\\.+", "");
        if (base.length() > 100) base = base.substring(0, 100);
        if (base.isEmpty()) base = "foto";
        return base + ".jpg";
    }
}
