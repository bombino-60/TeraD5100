package it.terad5100;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import it.terad5100.core.TeraEngine;

/**
 * Unico punto per l'acquisizione/invio delle foto prodotto verso CRI Magazzino:
 * usato sia dallo scatto singolo nel dettaglio MEMORIA sia dall'invio multiplo dopo
 * "Invia al PC" / "Carica tutti i codici".
 *
 * Classifica le risposte del server:
 *  - OK: foto salvata (eventualmente sostituita);
 *  - PHOTO_EXISTS: l'articolo ha gia' una foto (serve conferma overwrite);
 *  - ITEM_NOT_FOUND: articolo assente in Magazzino;
 *  - UNAVAILABLE: Magazzino non raggiungibile, PC bloccato/sessione non pronta o errore di rete;
 *  - ERROR: altri errori del server.
 */
final class PhotoSender {
    enum Status { OK, PHOTO_EXISTS, ITEM_NOT_FOUND, UNAVAILABLE, ERROR }

    static final class Result {
        final Status status;
        final String message;
        final String itemCode;
        final String itemDescription;
        final String fileName;
        final boolean overwritten;
        final boolean draft;

        Result(Status status, String message, String itemCode, String itemDescription, String fileName, boolean overwritten) {
            this(status, message, itemCode, itemDescription, fileName, overwritten, false);
        }

        Result(Status status, String message, String itemCode, String itemDescription, String fileName, boolean overwritten, boolean draft) {
            this.status = status;
            this.message = message == null ? "" : message;
            this.itemCode = itemCode == null ? "" : itemCode;
            this.itemDescription = itemDescription == null ? "" : itemDescription;
            this.fileName = fileName == null ? "" : fileName;
            this.overwritten = overwritten;
            this.draft = draft;
        }
    }

    static final class LocalPhoto {
        final String rawCode;
        final String description;
        final String dataUrl;
        final String fileName;

        LocalPhoto(String rawCode, String description, String dataUrl, String fileName) {
            this.rawCode = rawCode == null ? "" : rawCode;
            this.description = description == null ? "" : description;
            this.dataUrl = dataUrl == null ? "" : dataUrl;
            this.fileName = fileName == null ? "" : fileName;
        }
    }

    private PhotoSender() {
    }

    /** Cerca il server CRI Magazzino (host del ricevitore + discovery/porte 48900-48909). */
    static MagazzinoClient.Server findServer(String hostHint) {
        return MagazzinoClient.findServer(hostHint);
    }

    /** Invia una singola foto: unico punto di invio/acquisizione per scatto singolo e batch. */
    static Result send(String hostHint, String rawCode, String description, String dataUrl, boolean overwrite) {
        MagazzinoClient.Server srv = findServer(hostHint);
        if (srv == null) {
            return new Result(Status.UNAVAILABLE,
                    "Magazzino non raggiungibile: verifica la Wi-Fi e attiva \"Telefono come lettore\" in CRI Magazzino sul PC.",
                    "", "", "", false);
        }
        return sendToServer(srv, rawCode, description, dataUrl, overwrite);
    }

    /** Invio su un server gia' individuato (usato dal batch per non ripetere la ricerca a ogni foto). */
    static Result sendToServer(MagazzinoClient.Server srv, String rawCode, String description, String dataUrl, boolean overwrite) {
        if (srv == null) {
            return new Result(Status.UNAVAILABLE, "Magazzino non raggiungibile.", "", "", "", false);
        }
        MagazzinoClient.UploadResult r = MagazzinoClient.uploadPhoto(srv, rawCode, description, dataUrl, overwrite);
        if (r.ok) {
            return new Result(Status.OK, r.message, r.itemCode, r.itemDescription, r.fileName, r.overwritten, r.draft);
        }
        if (r.status == 409 || "PHOTO_EXISTS".equals(r.code)) {
            return new Result(Status.PHOTO_EXISTS, r.message, r.itemCode, r.itemDescription, r.fileName, false);
        }
        if (r.status == 404 || "ITEM_NOT_FOUND".equals(r.code)) {
            return new Result(Status.ITEM_NOT_FOUND, r.message, r.itemCode, r.itemDescription, r.fileName, false);
        }
        if (r.status == 0 || r.status == 423 || "SESSION_LOCKED".equals(r.code)) {
            String msg = r.message == null || r.message.trim().isEmpty()
                    ? "Magazzino non disponibile."
                    : r.message.trim();
            return new Result(Status.UNAVAILABLE, msg, r.itemCode, r.itemDescription, r.fileName, false);
        }
        String msg = r.message == null || r.message.trim().isEmpty()
                ? "invio non riuscito (HTTP " + r.status + ")"
                : r.message.trim();
        return new Result(Status.ERROR, msg, r.itemCode, r.itemDescription, r.fileName, false);
    }

    /**
     * Foto presenti in MEMORIA: una voce per file foto (deduplicata), letta dalla copia interna.
     * Le foto restano sul telefono: questa funzione non cancella nulla.
     */
    static List<LocalPhoto> collectMemoryPhotos(Context ctx, List<TeraEngine.Record> memory) {
        Map<String, LocalPhoto> unique = new LinkedHashMap<String, LocalPhoto>();
        if (memory == null) return new ArrayList<LocalPhoto>();
        for (TeraEngine.Record rec : memory) {
            if (rec == null) continue;
            String fileName = PhotoEncoder.fileNameForCode(rec.raw);
            if (unique.containsKey(fileName)) continue;
            String dataUrl = PhotoStore.internalDataUrl(ctx, rec.raw);
            if (dataUrl == null) continue;
            unique.put(fileName, new LocalPhoto(rec.raw, rec.description, dataUrl, fileName));
        }
        return new ArrayList<LocalPhoto>(unique.values());
    }
}
