package it.terad5100;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import it.terad5100.core.MiniJson;

/**
 * Collegamento tra il lettore emulato (app) e il ricevitore USB virtuale (TeraD5100-Ricevitore.exe).
 * Protocollo: TCP, una riga JSON per messaggio, UTF-8, porta 51700 (ricerca UDP sulla porta 51701).
 */
final class LinkClient {
    interface Listener {
        void onLinkConnecting(String host, int port);

        void onLinkConnected(String host, int port, Map<String, Object> welcome);

        void onLinkDisconnected(String reason);

        void onLinkAck(String id, boolean ok, int count, boolean typed, String error);
    }

    static final int DEFAULT_PORT = 51700;
    static final int DISCOVERY_PORT = 51701;
    static final String DISCOVER_MAGIC = "TERAD5100_DISCOVER";
    static final String RECEIVER_APP = "TeraD5100-Ricevitore";

    static final class Found {
        String host;
        int port;
        String name;
        String version;

        String label() {
            return (name == null || name.isEmpty() ? host : name) + " · " + host + ":" + port;
        }
    }

    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object writeLock = new Object();
    private final java.util.concurrent.ExecutorService sender = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "terad5100-tx");
        t.setDaemon(true);
        return t;
    });

    private volatile boolean connecting = false;
    private volatile boolean connected = false;
    private volatile Socket socket;
    private volatile PrintWriter writer;
    private volatile String host = "";
    private volatile int port = DEFAULT_PORT;
    private volatile int generation = 0;

    LinkClient(Listener listener) {
        this.listener = listener;
    }

    boolean isConnected() {
        Socket s = socket;
        return connected && s != null && s.isConnected() && !s.isClosed();
    }

    boolean isConnecting() {
        return connecting;
    }

    String endpoint() {
        return host + ":" + port;
    }

    void connect(final String host, final int port) {
        if (host == null || host.trim().isEmpty() || port <= 0 || port > 65535) return;
        if (connecting) return;
        if (connected && host.equals(this.host) && port == this.port && isConnected()) return;
        closeSocket(false, null);
        final int gen = ++generation;
        this.host = host.trim();
        this.port = port;
        connecting = true;
        main.post(() -> listener.onLinkConnecting(host.trim(), port));
        Thread t = new Thread(() -> runConnection(gen), "terad5100-link");
        t.setDaemon(true);
        t.start();
    }

    private void runConnection(int gen) {
        Socket s = null;
        try {
            s = new Socket();
            s.connect(new InetSocketAddress(host, port), 3000);
            s.setTcpNoDelay(true);
            s.setKeepAlive(true);
            if (gen != generation) {
                closeQuietly(s);
                return;
            }
            socket = s;
            writer = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"), false);
            BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));

            Map<String, Object> hello = new LinkedHashMap<String, Object>();
            hello.put("v", 1);
            hello.put("type", "hello");
            hello.put("role", "scanner");
            hello.put("model", "Tera D5100");
            hello.put("fw", "02.1.04");
            hello.put("device", (Build.MANUFACTURER + " " + Build.MODEL).trim());
            if (!send(hello) || gen != generation) throw new IOException("Invio hello non riuscito");

            String line;
            while ((line = reader.readLine()) != null) {
                if (gen != generation) break;
                handleLine(line);
            }
            final boolean wasConnected = connected;
            if (gen == generation) finishDisconnect(connected ? "Il ricevitore ha chiuso la connessione" : "Connessione chiusa dal ricevitore", wasConnected);
        } catch (SocketTimeoutException e) {
            if (gen == generation) finishDisconnect("Ricevitore non raggiungibile (timeout)", false);
        } catch (Exception e) {
            android.util.Log.e("TeraD5100", "Link: " + e.getClass().getSimpleName() + " " + e.getMessage());
            if (gen == generation) finishDisconnect(e.getMessage() == null ? "Errore di rete" : e.getMessage(), false);
        } finally {
            closeQuietly(s);
        }
    }

    private void finishDisconnect(String reason, boolean notify) {
        boolean wasConnecting = connecting;
        boolean wasConnected = connected || wasConnecting;
        connecting = false;
        connected = false;
        socket = null;
        writer = null;
        if (notify || wasConnected) {
            final String r = reason;
            main.post(() -> listener.onLinkDisconnected(r));
        }
    }

    private void handleLine(String line) {
        if (line == null || line.trim().isEmpty()) return;
        Map<String, Object> m;
        try {
            m = MiniJson.parseObject(line);
        } catch (Exception e) {
            return;
        }
        String type = MiniJson.str(m, "type", "");
        if ("welcome".equals(type)) {
            android.util.Log.d("TeraD5100", "RX welcome da " + host + ":" + port);
            boolean was = connected;
            connecting = false;
            connected = true;
            final String h = host;
            final int p = port;
            if (!was) main.post(() -> listener.onLinkConnected(h, p, m));
        } else if ("ack".equals(type)) {
            final String id = MiniJson.str(m, "id", "");
            final boolean ok = MiniJson.bool(m, "ok", true);
            final int count = MiniJson.integer(m, "count", 0);
            final boolean typed = MiniJson.bool(m, "typed", false);
            final String error = MiniJson.str(m, "error", "");
            main.post(() -> listener.onLinkAck(id, ok, count, typed, error));
        }
        // "pong" e altri messaggi informativi: ignorati
    }

    /**
     * Accoda un messaggio al thread di trasmissione dedicato (le scritture su socket non possono
     * avvenire sul thread principale di Android). Restituisce false se non c'e' una connessione.
     */
    boolean send(final Map<String, Object> msg) {
        final PrintWriter w = writer;
        if (w == null) return false;
        final String line = MiniJson.stringify(msg);
        try {
            sender.execute(() -> {
                try {
                    synchronized (writeLock) {
                        w.print(line);
                        w.print('\n');
                        w.flush();
                        if (w.checkError()) android.util.Log.w("TeraD5100", "TX errore su socket");
                    }
                } catch (Exception e) {
                    android.util.Log.e("TeraD5100", "TX eccezione", e);
                }
            });
            return true;
        } catch (Exception e) {
            android.util.Log.e("TeraD5100", "TX accodamento fallito", e);
            return false;
        }
    }

    void disconnect() {
        generation++;
        closeSocket(true, "Disconnesso");
    }

    private void closeSocket(boolean notify, String reason) {
        boolean was = connecting || connected;
        connecting = false;
        connected = false;
        Socket s = socket;
        socket = null;
        PrintWriter w = writer;
        writer = null;
        if (w != null) {
            try {
                w.close();
            } catch (Exception ignored) {
            }
        }
        closeQuietly(s);
        if (notify && was) {
            final String r = reason == null ? "Disconnesso" : reason;
            main.post(() -> listener.onLinkDisconnected(r));
        }
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** Ricerca del ricevitore in rete locale via UDP broadcast. Bloccante: chiamare da un thread di sfondo. */
    static List<Found> discover(int port, int timeoutMs) {
        List<Found> out = new ArrayList<Found>();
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
                    sock.send(new DatagramPacket(msg, msg.length, InetAddress.getByName(t), port));
                } catch (Exception ignored) {
                }
            }
            long end = System.currentTimeMillis() + timeoutMs;
            Map<String, Found> uniq = new LinkedHashMap<String, Found>();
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
                    if (!RECEIVER_APP.equals(MiniJson.str(m, "app", ""))) continue;
                    Found f = new Found();
                    f.host = p.getAddress().getHostAddress();
                    f.port = MiniJson.integer(m, "port", port);
                    f.name = MiniJson.str(m, "host", f.host);
                    f.version = MiniJson.str(m, "version", "");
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
}
