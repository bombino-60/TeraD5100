package it.terad5100;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Salvataggio locale della foto prodotto sul telefono (modalita' memorizzazione o offline):
 * Pictures/TeraD5100/&lt;codice rilevato&gt;.jpg, sovrascrivendo se esiste gia' lo stesso nome.
 */
final class PhotoStore {
    private PhotoStore() {
    }

    static String saveLocal(Context ctx, String rawCode, String dataUrl) throws IOException {
        if (dataUrl == null) throw new IOException("foto mancante");
        int comma = dataUrl.indexOf(',');
        if (comma < 0) throw new IOException("foto non valida");
        byte[] jpeg;
        try {
            jpeg = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
        } catch (Exception e) {
            throw new IOException("foto non valida");
        }
        if (jpeg.length < 32) throw new IOException("foto vuota");
        String fileName = PhotoEncoder.fileNameForCode(rawCode);
        if (Build.VERSION.SDK_INT >= 29) {
            return saveToGallery(ctx, fileName, jpeg);
        }
        File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "TeraD5100");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("cartella non accessibile");
        File out = new File(dir, fileName);
        FileOutputStream fos = new FileOutputStream(out);
        try {
            fos.write(jpeg);
            fos.flush();
        } finally {
            fos.close();
        }
        return out.getAbsolutePath();
    }

    private static String saveToGallery(Context ctx, String fileName, byte[] jpeg) throws IOException {
        ContentResolver resolver = ctx.getContentResolver();
        String relPath = Environment.DIRECTORY_PICTURES + "/TeraD5100/";
        // Stesso nome: sostituisce il file esistente nella cartella Pictures/TeraD5100.
        Cursor c = null;
        try {
            c = resolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID},
                    MediaStore.Images.Media.DISPLAY_NAME + "=? AND " + MediaStore.Images.Media.RELATIVE_PATH + "=?",
                    new String[]{fileName, relPath},
                    null);
            while (c != null && c.moveToNext()) {
                long id = c.getLong(0);
                Uri old = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                try {
                    resolver.delete(old, null, null);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, relPath);
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("impossibile creare il file nella galleria");
        OutputStream os = resolver.openOutputStream(uri);
        if (os == null) {
            try {
                resolver.delete(uri, null, null);
            } catch (Exception ignored) {
            }
            throw new IOException("impossibile scrivere il file nella galleria");
        }
        try {
            os.write(jpeg);
            os.flush();
        } finally {
            os.close();
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Images.Media.IS_PENDING, 0);
        resolver.update(uri, done, null, null);
        return relPath + fileName;
    }
}
