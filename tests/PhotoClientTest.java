package it.terad5100;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import it.terad5100.core.MiniJson;

/**
 * Test JVM del client HTTP TeraD5100 -> CRI Magazzino (MagazzinoClient) con un finto server
 * locale: verifica ping, invio foto, risposta 409 PHOTO_EXISTS e conferma di sovrascrittura.
 * Uso: java -cp build/testclasses it.terad5100.PhotoClientTest
 */
public final class PhotoClientTest {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean cond) {
        check(name, cond, null);
    }

    private static void check(String name, boolean cond, String detail) {
        if (cond) {
            passed++;
            System.out.println("OK   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + (detail == null ? "" : " - " + detail));
        }
    }

    public static void main(String[] args) throws Exception {
        final String rawCode = "01008848380237031728100810260408-0952";
        final String dataUrl = "data:image/jpeg;base64,/9j/AAAA";
        final AtomicInteger photoCalls = new AtomicInteger(0);
        final AtomicReference<String> lastCode = new AtomicReference<String>("");
        final AtomicReference<String> lastDataUrl = new AtomicReference<String>("");
        final AtomicReference<String> lastName = new AtomicReference<String>("");
        final AtomicBoolean lastOverwrite = new AtomicBoolean(false);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/ping", new HttpHandler() {
            @Override
            public void handle(HttpExchange ex) throws java.io.IOException {
                respond(ex, 200, "{\"ok\":true,\"app\":\"cri-magazzino\",\"name\":\"PC Test\",\"port\":48900}");
            }
        });
        server.createContext("/api/tera-photo", new HttpHandler() {
            @Override
            public void handle(HttpExchange ex) throws java.io.IOException {
                String bodyText = readAll(ex.getRequestBody());
                Map<String, Object> body = MiniJson.parseObject(bodyText);
                lastCode.set(MiniJson.str(body, "code", ""));
                lastDataUrl.set(MiniJson.str(body, "dataUrl", ""));
                lastName.set(MiniJson.str(body, "name", ""));
                boolean overwrite = MiniJson.bool(body, "overwrite", false);
                lastOverwrite.set(overwrite);
                int n = photoCalls.incrementAndGet();
                if (!overwrite) {
                    respond(ex, 409, "{\"ok\":false,\"code\":\"PHOTO_EXISTS\",\"message\":\"Il prodotto ART-1 - Prodotto ha gia' una foto in magazzino.\","
                            + "\"data\":{\"itemId\":1,\"code\":\"ART-1\",\"description\":\"Prodotto\"}}");
                    return;
                }
                respond(ex, 200, "{\"ok\":true,\"data\":{\"itemId\":1,\"code\":\"ART-1\",\"description\":\"Prodotto\","
                        + "\"source\":\"TeraD5100\",\"updatedAt\":\"2026-12-29T10:00:00.000Z\",\"overwritten\":true,"
                        + "\"fileName\":\"884838023703.jpg\"}}");
            }
        });
        server.start();
        int port = server.getAddress().getPort();
        try {
            MagazzinoClient.Server pinged = MagazzinoClient.ping("127.0.0.1", port);
            check("ping: server CRI Magazzino riconosciuto", pinged != null && "PC Test".equals(pinged.name) && pinged.port == port,
                    pinged == null ? "null" : pinged.label());

            MagazzinoClient.Server srv = new MagazzinoClient.Server();
            srv.host = "127.0.0.1";
            srv.port = port;

            MagazzinoClient.UploadResult first = MagazzinoClient.uploadPhoto(srv, rawCode, "Prodotto test", dataUrl, false);
            check("prima foto senza overwrite: 409 PHOTO_EXISTS", first.status == 409 && "PHOTO_EXISTS".equals(first.code) && !first.ok,
                    first.status + " " + first.code + " " + first.message);
            check("409: dati articolo per la conferma", "ART-1".equals(first.itemCode) && "Prodotto".equals(first.itemDescription));
            check("richiesta: codice, nome, foto e overwrite=false", rawCode.equals(lastCode.get()) && "Prodotto test".equals(lastName.get()) && dataUrl.equals(lastDataUrl.get()) && !lastOverwrite.get());

            MagazzinoClient.UploadResult second = MagazzinoClient.uploadPhoto(srv, rawCode, "Prodotto test", dataUrl, true);
            check("conferma sovrascrittura: 200 ok e overwritten", second.ok && second.status == 200 && second.overwritten
                    && "TeraD5100".equals(second.source) && "ART-1".equals(second.itemCode)
                    && "884838023703.jpg".equals(second.fileName),
                    second.status + " " + second.message + " overwritten=" + second.overwritten);
            check("richiesta: overwrite=true", lastOverwrite.get() && photoCalls.get() == 2);

            MagazzinoClient.UploadResult bad = MagazzinoClient.uploadPhoto(srv, rawCode, "Prodotto test", "non-una-foto", false);
            // Il finto server risponde comunque 409 perche' non valida il contenuto: qui basta verificare il parsing.
            check("risposta di errore gestita senza eccezioni", bad.status == 409 && !bad.ok);
        } finally {
            server.stop(0);
        }

        System.out.println("\nTest client foto Magazzino: " + passed + " superati, " + failed + " falliti");
        if (failed > 0) System.exit(1);
    }

    private static void respond(HttpExchange ex, int status, String json) throws java.io.IOException {
        byte[] out = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, out.length);
        OutputStream os = ex.getResponseBody();
        try {
            os.write(out);
        } finally {
            os.close();
        }
    }

    private static String readAll(InputStream is) throws java.io.IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}
