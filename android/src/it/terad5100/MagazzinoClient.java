package it.terad5100;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import it.terad5100.core.MiniJson;

/**
 * Collegamento HTTP all'app CRI Magazzino sul PC per inviare la foto del prodotto letta
 * dall'app TeraD5100. Il server "Telefono come lettore" di CRI Magazzino risponde anche alla
 * discovery UDP (CRIMAG_LETTORE_DISCOVER_V1) e accetta POST /api/tera-photo con JSON
 * { code, name, dataUrl, overwrite }.
 */
final class MagazzinoClient {
    static final int DEFAULT_PORT = 48900;
    static final int DISCOVERY_PORT = 48901;
    static final String DISCOVER_MAGIC = "CRIMAG_LETTORE_DISCOVER_V1";
    static final String APP_ID = "cri-magazzino";

    private static final int CONNECT_TIMEOUT_MS = 1200;
    private static final int PING_CONNECT_TIMEOUT_MS = 400;
    private static final int PING_READ_TIMEOUT_MS = 700;
    private static final int UPLOAD_READ_TIMEOUT_MS = 20000;

    private MagazzinoClient() {
    }

    static final class Server {
        String host;
        int port;
        String name;

        String label() {
            return (name == null || name.isEmpty() ? host : name) + " \u2014 " + host + ":" + port;
        }
    }

    static final class UploadResult {
        boolean ok;
        int status;
        String code = "";
        String message = "";
        String itemCode = "";
        String itemDescription = "";
        String source = "";
        String fileName = "";
        boolean overwritten;
        boolean draft;
    }

    /**
     * Cerca il server CRI Magazzino: prova l'host del ricevitore sulla porta predefinita,
     * poi la discovery UDP e infine le porte 48900-48909 dello stesso host.
     * Bloccante: chiamare da un thread di sfondo.
     */
    static Server findServer(String hostHint) {
        String hint = hostHint == null ? "" : hostHint.trim();
        if (!hint.isEmpty()) {
            Server direct = ping(hint, DEFAULT_PORT);
            if (direct != null) return direct;
        }
        List<Server> found = discover();
        if (!found.isEmpty()) {
            if (!hint.isEmpty()) {
                for (Server s : found) {
                    if (hint.equals(s.host)) return s;
                }
            }
            return found.get(0);
        }
        if (!hint.isEmpty()) {
            for (int port = DEFAULT_PORT + 1; port <= DEFAULT_PORT + 9; port++) {
                Server s = ping(hint, port);
                if (s != null) return s;
            }
        }
        return null;
    }

    static Server ping(String host, int port) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + host + ":" + port + "/api/ping");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(PING_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(PING_READ_TIMEOUT_MS);
            conn.setRequestMethod("GET");
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json");
            if (conn.getResponseCode() != 200) return null;
            InputStream is = conn.getInputStream();
            String text = readAll(is);
            Map<String, Object> m = MiniJson.parseObject(text);
            if (!APP_ID.equals(MiniJson.str(m, "app", ""))) return null;
            Server s = new Server();
            s.host = host;
            s.port = port;
            s.name = MiniJson.str(m, "name", host);
            return s;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Discovery UDP broadcast del server CRI Magazzino (stessa logica del ricevitore Tera). */
    static List<Server> discover() {
        List<Server> out = new ArrayList<Server>();
        DatagramSocket sock = null;
        try {
            sock = new DatagramSocket();
            sock.setBroadcast(true);
            sock.setSoTimeout(150);
            byte[] msg = DISCOVER_MAGIC.getBytes("UTF-8");
            Set<String> targets = new HashSet<String>();
            targets.add("255.255.255.255");
            try {
                Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
                while (nis != null && nis.hasMoreElements()) {
                    NetworkInterface ni = nis.nextElement();
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                        InetAddress b = ia.getBroadcast();
                        if (b != null) targets.add(b.getHostAddress());
                    }
                }
            } catch (Exception ignored) {
            }
            for (String t : targets) {
                try {
                    sock.send(new DatagramPacket(msg, msg.length, InetAddress.getByName(t), DISCOVERY_PORT));
                } catch (Exception ignored) {
                }
            }
            long end = System.currentTimeMillis() + 900;
            Map<String, Server> uniq = new LinkedHashMap<String, Server>();
            byte[] buf = new byte[1024];
            while (System.currentTimeMillis() < end) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    sock.receive(p);
                    String s = new String(p.getData(), 0, p.getLength(), "UTF-8");
                    Map<String, Object> m;
                    try {
                        m = MiniJson.parseObject(s);
                    } catch (Exception e) {
                        continue;
                    }
                    if (!APP_ID.equals(MiniJson.str(m, "app", ""))) continue;
                    Server f = new Server();
                    f.host = p.getAddress().getHostAddress();
                    f.port = MiniJson.integer(m, "port", DEFAULT_PORT);
                    f.name = MiniJson.str(m, "name", f.host);
                    String key = f.host + ":" + f.port;
                    if (!uniq.containsKey(key)) {
                        uniq.put(key, f);
                        out.add(f);
                    }
                    if (out.size() >= 6) break;
                } catch (SocketTimeoutException ignored) {
                } catch (IOException e) {
                    break;
                }
                try {
                    sock.setSoTimeout(120);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (sock != null) sock.close();
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static UploadResult uploadPhoto(Server srv, String rawCode, String description, String dataUrl, boolean overwrite) {
        UploadResult r = new UploadResult();
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + srv.host + ":" + srv.port + "/api/tera-photo");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(UPLOAD_READ_TIMEOUT_MS);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setDoInput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");

            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("code", rawCode == null ? "" : rawCode);
            body.put("name", description == null ? "" : description);
            body.put("dataUrl", dataUrl);
            body.put("overwrite", overwrite);
            byte[] out = MiniJson.stringify(body).getBytes("UTF-8");
            conn.setFixedLengthStreamingMode(out.length);
            OutputStream os = conn.getOutputStream();
            try {
                os.write(out);
                os.flush();
            } finally {
                os.close();
            }

            int status = conn.getResponseCode();
            InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = is == null ? "" : readAll(is);
            r.status = status;
            Map<String, Object> m = null;
            try {
                m = MiniJson.parseObject(text);
            } catch (Exception ignored) {
            }
            if (m != null) {
                r.ok = MiniJson.bool(m, "ok", false) && status >= 200 && status < 300;
                r.code = MiniJson.str(m, "code", "");
                r.message = MiniJson.str(m, "message", "");
                Object dataObj = m.get("data");
                if (dataObj instanceof Map) {
                    Map<String, Object> data = (Map<String, Object>) dataObj;
                    r.itemCode = MiniJson.str(data, "code", "");
                    r.itemDescription = MiniJson.str(data, "description", "");
                    r.source = MiniJson.str(data, "source", "");
                    r.fileName = MiniJson.str(data, "fileName", "");
                    r.overwritten = MiniJson.bool(data, "overwritten", false);
                    r.draft = MiniJson.bool(data, "draft", false);
                }
            } else {
                r.message = "Risposta non valida dal server Magazzino (HTTP " + status + ").";
            }
            return r;
        } catch (Exception e) {
            r.ok = false;
            r.status = 0;
            r.message = e.getMessage() == null ? "connessione non riuscita" : e.getMessage();
            return r;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws IOException {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            try {
                is.close();
            } catch (Exception ignored) {
            }
        }
    }
}
