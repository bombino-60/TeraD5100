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
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Salvataggio locale della foto prodotto sul telefono:
 * - copia interna nell'app (files/foto_prodotto/<codice>.jpg) per mostrarla nel dettaglio;
 * - copia in Pictures/TeraD5100/<codice>.jpg in modalita' memorizzazione o offline.
 */
final class PhotoStore {
    private PhotoStore() {
    }

    private static byte[] decodeJpeg(String dataUrl) throws IOException {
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
        return jpeg;
    }

    /** File interno della foto prodotto mostrata nel dettaglio codice (o null se non scattata). */
    static File internalFile(Context ctx, String rawCode) {
        return new File(new File(ctx.getFilesDir(), "foto_prodotto"), PhotoEncoder.fileNameForCode(rawCode));
    }

    /** Data URL JPEG della copia interna della foto prodotto, o null se non presente. */
    static String internalDataUrl(Context ctx, String rawCode) {
        File f = internalFile(ctx, rawCode);
        if (!f.exists() || f.length() < 32 || f.length() > 4 * 1024 * 1024) return null;
        FileInputStream fis = null;
        try {
            byte[] bytes = new byte[(int) f.length()];
            fis = new FileInputStream(f);
            int off = 0;
            while (off < bytes.length) {
                int n = fis.read(bytes, off, bytes.length - off);
                if (n < 0) break;
                off += n;
            }
            if (off < 32) return null;
            if (off != bytes.length) {
                byte[] cut = new byte[off];
                System.arraycopy(bytes, 0, cut, 0, off);
                bytes = cut;
            }
            return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        } finally {
            if (fis != null) {
                try {
                    fis.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    static void saveInternal(Context ctx, String rawCode, String dataUrl) throws IOException {
        byte[] jpeg = decodeJpeg(dataUrl);
        File dir = new File(ctx.getFilesDir(), "foto_prodotto");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("cartella interna non accessibile");
        File out = new File(dir, PhotoEncoder.fileNameForCode(rawCode));
        File tmp = new File(dir, out.getName() + ".tmp");
        FileOutputStream fos = new FileOutputStream(tmp);
        try {
            fos.write(jpeg);
            fos.flush();
        } finally {
            fos.close();
        }
        if (out.exists() && !out.delete()) {
            // ignore: sovrascrittura sotto
        }
        if (!tmp.renameTo(out)) {
            // Ripiego: scrittura diretta.
            FileOutputStream fos2 = new FileOutputStream(out);
            try {
                fos2.write(jpeg);
                fos2.flush();
            } finally {
                fos2.close();
            }
            // ignore
            tmp.delete();
        }
    }

    static void deleteInternal(Context ctx, String rawCode) {
        File f = internalFile(ctx, rawCode);
        if (f.exists()) {
            // ignore
            f.delete();
        }
    }

    /** Cancella tutte le copie interne delle foto prodotto (es. Cancella memoria). */
    static void deleteAllInternal(Context ctx) {
        try {
            File dir = new File(ctx.getFilesDir(), "foto_prodotto");
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    try {
                        f.delete();
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** Cancella tutte le foto in Pictures/TeraD5100 (es. Cancella memoria). */
    static void deleteAllLocal(Context ctx) {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver resolver = ctx.getContentResolver();
            String relPath = Environment.DIRECTORY_PICTURES + "/TeraD5100/";
            Cursor c = null;
            try {
                c = resolver.query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Images.Media._ID},
                        MediaStore.Images.Media.RELATIVE_PATH + "=?",
                        new String[]{relPath},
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
        } else {
            try {
                File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "TeraD5100");
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        try {
                            f.delete();
                        } catch (Exception ignored) {
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    static String saveLocal(Context ctx, String rawCode, String dataUrl) throws IOException {
        byte[] jpeg = decodeJpeg(dataUrl);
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

    /** Cancella la copia in Pictures/TeraD5100 (se presente) per il codice indicato. */
    static void deleteLocal(Context ctx, String rawCode) {
        String fileName = PhotoEncoder.fileNameForCode(rawCode);
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver resolver = ctx.getContentResolver();
            String relPath = Environment.DIRECTORY_PICTURES + "/TeraD5100/";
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
        } else {
            try {
                File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "TeraD5100");
                File out = new File(dir, fileName);
                if (out.exists()) {
                    // ignore
                    out.delete();
                }
            } catch (Exception ignored) {
            }
        }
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
