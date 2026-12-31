package it.terad5100;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageFormat;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import it.terad5100.core.EscapeChart;
import it.terad5100.core.Gs1Parser;
import it.terad5100.core.MiniJson;
import it.terad5100.core.Settings;
import it.terad5100.core.TeraEngine;
import it.terad5100.core.TeraEngine.Input;
import it.terad5100.core.TeraEngine.Outcome;
import it.terad5100.core.TeraEngine.WireItem;

/**
 * TeraD5100 — emulatore del lettore Tera D5100 (2D Barcode Reader, manuale TR-UM017-IT-ZQ Ver.02.1.04).
 *
 * Schermata principale semplificata:
 *  - intestazione con il LED di stato (blu = collegato al ricevitore; tocca il LED per il collegamento)
 *    e la batteria;
 *  - pulsante GRILLETTO che apre la fotocamera (ScanActivity): letto il codice, l'emulatore lo elabora
 *    (comando di configurazione o dato) e torna qui;
 *  - MEMORIA: elenco dei codici in memoria flash, ciascuno con la ✕ per rimuoverlo;
 *  - CRONOLOGIA LETTURE: chiusa per impostazione predefinita, si apre toccando il titolo.
 * Il dialogo con il PC avviene tramite TeraD5100-Ricevitore.exe (ricevitore USB virtuale).
 */
public class MainActivity extends Activity implements LinkClient.Listener {
    private static final String PREFS = "terad5100";
    private static final int HISTORY_MAX = 40;
    private static final long ACK_TIMEOUT_MS = 2600L;
    private static final int LED_BLUE = 0xFF4F8DF7;
    private static final int LED_IDLE = 0xFF1F6F5A;
    private static final int REQ_CAMERA_MAIN = 62;
    private static final int REQ_ADV_SCAN = 101;
    private static final int REQ_PRODUCT_PHOTO = 81;

    private final TeraEngine engine = new TeraEngine();
    private LinkClient link;
    private Feedback feedback;
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private String host = "";
    private int port = LinkClient.DEFAULT_PORT;
    private boolean userDisconnected = false;
    private boolean discovering = false;
    private boolean pairingPending = false;
    private String receiverName = "";
    private String connectedHost = "";
    private int connectedPort = 0;
    private boolean receiverHid = true;
    private boolean linkConnected = false;
    private boolean linkConnecting = false;
    private String linkError = "";

    private LastRead last;
    private final List<LastRead> history = new ArrayList<LastRead>();
    private final Map<String, PendingTx> pendingTx = new HashMap<String, PendingTx>();
    private int txCounter = 0;
    private int statusTick = 0;
    private String lastManualCode = "%%SpecCode17";
    private List<LinkClient.Found> lastFound = new ArrayList<LinkClient.Found>();
    private boolean historyExpanded = false;
    private boolean advancedScanning = false;

    private static final class PendingTx {
        String id;
        Outcome outcome;
        Runnable timeout;
    }

    /** Modello di visualizzazione di una lettura (usato per la cronologia). */
    private static final class LastRead {
        String status = "";
        String label = "";
        String group = "";
        String raw = "";
        String format = "";
        String wireText = "";
        String wireCaption = "";
        String hexText = "";
        String message = "";
        long time = 0;
        int records = 0;

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("status", status);
            m.put("label", label);
            m.put("group", group);
            m.put("raw", raw);
            m.put("format", format);
            m.put("wireText", wireText);
            m.put("wireCaption", wireCaption);
            m.put("hexText", hexText);
            m.put("message", message);
            m.put("time", time);
            m.put("records", records);
            return m;
        }

        static LastRead fromMap(Map<String, Object> m) {
            if (m == null) return null;
            LastRead r = new LastRead();
            r.status = MiniJson.str(m, "status", "");
            r.label = MiniJson.str(m, "label", "");
            r.group = MiniJson.str(m, "group", "");
            r.raw = MiniJson.str(m, "raw", "");
            r.format = MiniJson.str(m, "format", "");
            r.wireText = MiniJson.str(m, "wireText", "");
            r.wireCaption = MiniJson.str(m, "wireCaption", "");
            r.hexText = MiniJson.str(m, "hexText", "");
            r.message = MiniJson.str(m, "message", "");
            r.time = MiniJson.lng(m, "time", 0);
            r.records = MiniJson.integer(m, "records", 0);
            return r;
        }
    }

    // ---------------- viste ----------------
    private LedView led;
    private TextView batteryText;
    private TriggerButton trigger;
    private TextView triggerHint;
    private TextView memCount;
    private TextView memEmpty;
    private LinearLayout memList;
    private LinearLayout historyBody;
    private LinearLayout historyList;
    private TextView historyHeaderCount;
    private TextView historyChevron;
    private TextView historyEmpty;
    private TextView menuButton;
    private TextView modeChip;

    // mirino: anteprima fotocamera per inquadrare il codice prima di premere GRILLETTO
    private SurfaceView previewSurface;
    private SurfaceHolder previewHolder;
    private PreviewOverlayView previewOverlay;
    private TextView previewNote;
    private FrameLayout previewBox;
    private HandlerThread previewThread;
    private Handler previewHandler;
    private Camera previewCamera;
    private boolean previewSurfaceReady = false;
    private boolean previewActive = false;
    private boolean previewPermissionRequested = false;
    private int previewW = 0;
    private int previewH = 0;
    private int previewDisplayOrientation = 0;
    private int[] rotationOrder = {0, 1, -1, 2};

    // Scansione sul mirino: la fotocamera e' sempre la stessa (stesso preview, stesso zoom/inquadratura).
    // Con scanActive=false i frame del mirino NON vengono decodificati: serve solo a inquadrare.
    private volatile boolean scanActive = false;
    private volatile BarcodeDecoder decoder;
    private int scanAttempts = 0;
    private long lastDecodeAt = 0;
    private long lastFocusAt = 0;
    private int zoomValue = 0;
    private boolean torchSupported = false;
    private boolean torchOn = false;
    private TextView torchButton;
    private TextView previewState;

    // Aggancio del codice: quando ZXing riconosce un codice si mostra per un attimo il riquadro
    // verde attorno al codice + la pillola verde "agganciato", poi si elabora il codice.
    private static final long LOCK_SHOW_MS = 650L;
    private volatile boolean lockPending = false;
    private volatile boolean lockShown = false;
    private float[] lockPoints;       // coppie (x,y) normalizzate rispetto al preview mostrato
    private Runnable lockCommit;

    // Foto prodotto: ProductPhotoActivity restituisce il JPEG; poi invio a CRI Magazzino o salvataggio locale.
    private String pendingPhotoRaw = "";
    private String pendingPhotoDescription = "";
    private PhotoSection pendingPhotoSection;

    /** Sezione Foto prodotto del dettaglio codice: pulsante Scatta oppure anteprima con X per rimuoverla. */
    private static final class PhotoSection {
        String rawCode = "";
        FrameLayout previewBox;
        ImageView preview;
        TextView removeBtn;
        TextView takeBtn;
        TextView status;
    }

    // dialogo connessione
    private AlertDialog connDialog;
    private TextView connDialogStatus;
    private EditText connHostEdit, connPortEdit;
    private LinearLayout connFoundBox;

    /** Codice da mostrare nell'interfaccia: senza GS (0x1D), con gli altri controlli in escape visibile. */
    private static String visibleCode(String raw) {
        if (raw == null) return "";
        return TeraEngine.escapeVisible(raw.replace("\u001d", ""));
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    /* ==================== ciclo di vita ==================== */

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        feedback = new Feedback(this);
        link = new LinkClient(this);

        loadState();
        buildUi();
        FullScreen.enable(this);
        refreshAll();

        if (!hasCameraPermission() && !previewPermissionRequested) {
            previewPermissionRequested = true;
            requireCameraPermission();
        } else if (!hasCameraPermission()) {
            showPreviewNote("Permesso fotocamera necessario per inquadrare i codici.\nTocca qui per concederlo.");
        }

        if (!host.isEmpty()) {
            link.connect(host, port);
        } else {
            ui.postDelayed(() -> startDiscovery(true), 400);
        }
        ui.postDelayed(retryTick, 5000);
    }

    @Override
    protected void onResume() {
        super.onResume();
        FullScreen.enable(this);
        previewActive = true;
        if (previewSurfaceReady) startPreviewCamera();
        refreshAll();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) FullScreen.enable(this);
    }

    @Override
    protected void onPause() {
        cancelLock();
        scanActive = false;
        decoder = null;
        if (previewHandler != null) previewHandler.post(() -> setTorchOnThread(false));
        previewActive = false;
        stopPreviewCamera(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        previewActive = false;
        stopPreviewCamera(true);
        if (previewThread != null) {
            previewThread.quitSafely();
            previewThread = null;
            previewHandler = null;
        }
        if (link != null) link.disconnect();
        if (feedback != null) feedback.release();
        super.onDestroy();
    }

    private final Runnable retryTick = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing() && !isDestroyed()) {
                if (!link.isConnected() && !link.isConnecting() && !userDisconnected && !pairingPending) {
                    if (!host.isEmpty()) link.connect(host, port);
                    else if (!discovering) startDiscovery(true);
                }
                if (link.isConnected() && (++statusTick % 6 == 0)) sendStatus();
                ui.postDelayed(this, 5000);
            }
        }
    };

    /* ==================== persistenza ==================== */

    private void loadState() {
        try {
            String e = prefs.getString("engine", "");
            if (!e.isEmpty()) engine.fromMap(MiniJson.parseObject(e));
        } catch (Exception ignored) {
        }
        // Una tantum: nelle versioni precedenti il Data Matrix poteva restare Off nelle impostazioni
        // salvate sul telefono. Lo si riattiva per chi aggiorna (poi 66B790 torna a spegnerlo).
        if (!prefs.getBoolean("dmDefaultOn", false)) {
            engine.settings.sym.put("datamatrix", true);
            prefs.edit().putBoolean("dmDefaultOn", true).apply();
            saveEngine();
        }
        // Una tantum: Sostituzione GS Off (come il default del manuale): il carattere GS (0x1D) non
        // viene trasmesso né mostrato. I codici GS1 restano comunque normalizzati con gli AI tra
        // parentesi, quindi lotto/date non perdono i separatori.
        if (!prefs.getBoolean("gsDefaultOff", false)) {
            engine.settings.gs = false;
            prefs.edit().putBoolean("gsDefaultOff", true).apply();
            saveEngine();
        }
        // Una tantum: terminatore LF & CR (default del manuale, %%SpecCode9E) nell'app, cosi' ogni
        // codice letto va a capo al termine (una riga per codice) senza a capo intermedi nel codice.
        // Si cambia con i codici del manuale (%%SpecCode9E LF&CR, 9F Nessuno, 9C CR, 9D LF, A2 TAB).
        if (!prefs.getBoolean("terminatorLfcrDefault", false)) {
            engine.settings.terminator = "lfcr";
            prefs.edit().putBoolean("terminatorLfcrDefault", true).apply();
            saveEngine();
        }
        try {
            String l = prefs.getString("last", "");
            if (!l.isEmpty()) last = LastRead.fromMap(MiniJson.parseObject(l));
        } catch (Exception ignored) {
        }
        try {
            String h = prefs.getString("history", "");
            if (!h.isEmpty()) {
                Map<String, Object> m = MiniJson.parseObject(h);
                List<Object> arr = MiniJson.list(m, "items");
                if (arr != null) {
                    for (Object o : arr) {
                        if (o instanceof Map) {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> mm = (Map<String, Object>) o;
                            LastRead r = LastRead.fromMap(mm);
                            if (r != null && history.size() < HISTORY_MAX) history.add(r);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        // la cronologia si mostra sempre dalla lettura piu' recente in cima
        java.util.Collections.sort(history, (a, b) -> Long.compare(b.time, a.time));
        host = prefs.getString("host", "");
        port = prefs.getInt("port", LinkClient.DEFAULT_PORT);
    }

    private void saveEngine() {
        prefs.edit().putString("engine", MiniJson.stringify(engine.toMap())).apply();
    }

    private void saveLast() {
        if (last == null) prefs.edit().remove("last").apply();
        else prefs.edit().putString("last", MiniJson.stringify(last.toMap())).apply();
    }

    private void saveHistory() {
        List<Object> arr = new ArrayList<Object>();
        for (LastRead r : history) arr.add(r.toMap());
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("items", arr);
        prefs.edit().putString("history", MiniJson.stringify(m)).apply();
    }

    private void saveEndpoint() {
        prefs.edit().putString("host", host).putInt("port", port).apply();
    }

    /* ==================== costruzione interfaccia ==================== */

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = Ui.column(this);
        // su schermi larghi il contenuto resta centrato con una larghezza massima leggibile
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int side = Math.max(dp(14), (screenW - dp(620)) / 2);
        root.setPadding(side, dp(18), side, dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        // ---- header: menu ☰ + titolo + LED di stato (blu = collegato) + batteria ----
        LinearLayout header = Ui.row(this);
        menuButton = Ui.text(this, "☰", 25f, Ui.TEXT, true);
        menuButton.setGravity(Gravity.CENTER);
        menuButton.setPadding(dp(2), dp(4), dp(14), dp(4));
        menuButton.setClickable(true);
        menuButton.setFocusable(true);
        menuButton.setContentDescription("Menu");
        menuButton.setOnClickListener(v -> showHamburgerMenu());
        header.addView(menuButton);

        LinearLayout titles = Ui.column(this);
        LinearLayout brand = Ui.row(this);
        brand.addView(Ui.text(this, "Tera", 25f, Ui.ORANGE, true));
        brand.addView(Ui.text(this, "D5100e", 25f, Ui.TEXT, true));
        titles.addView(brand);
        titles.addView(Ui.text(this, "Emulatore Tera D5100 · 2D Barcode Reader", 11f, Ui.MUTED, false));
        header.addView(titles, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        batteryText = Ui.text(this, "100%", 12.5f, Ui.TEXT, true);
        batteryText.setPadding(dp(8), dp(5), dp(8), dp(5));
        batteryText.setBackground(Ui.rounded(Ui.PANEL_2, dp(9)));
        batteryText.setOnLongClickListener(v -> {
            engine.chargeBattery();
            saveEngine();
            refreshAll();
            return true;
        });
        // LED: solo indicatore di stato (blu fisso = collegato al ricevitore, blu lampeggiante = accoppiamento)
        led = new LedView(this);
        LinearLayout.LayoutParams ledLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        ledLp.setMargins(dp(4), 0, dp(8), 0);
        header.addView(led, ledLp);
        header.addView(batteryText);
        root.addView(header);

        // ---- mirino: anteprima della fotocamera per inquadrare il codice senza scansionare ----
        LinearLayout previewCard = Ui.panel(this);
        previewCard.setPadding(dp(10), dp(10), dp(10), dp(10));
        int contentW = screenW - side * 2;
        int boxW = Math.max(dp(120), contentW - dp(20));
        int boxH = Math.round(boxW * 0.75f);
        if (boxH > dp(300)) boxH = dp(300);
        int surfW = Math.min(boxW, Math.round(boxH * 4f / 3f));
        int surfH = Math.round(surfW * 0.75f);

        previewBox = new FrameLayout(this);
        previewBox.setLayoutParams(Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, boxH));
        previewBox.setBackground(Ui.rounded(0xFF05090F, dp(12)));
        previewBox.setClickable(true);
        previewBox.setOnClickListener(v -> onPreviewBoxClick());

        previewSurface = new SurfaceView(this);
        previewBox.addView(previewSurface, new FrameLayout.LayoutParams(surfW, surfH, Gravity.CENTER));
        previewHolder = previewSurface.getHolder();
        previewHolder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                previewSurfaceReady = true;
                if (previewActive) startPreviewCamera();
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                previewSurfaceReady = false;
                stopPreviewCamera(false);
            }
        });
        previewOverlay = new PreviewOverlayView(this);
        previewBox.addView(previewOverlay, new FrameLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        previewNote = Ui.text(this, "Anteprima fotocamera", 12.5f, Ui.MUTED, false);
        previewNote.setGravity(Gravity.CENTER);
        previewNote.setPadding(dp(12), dp(8), dp(12), dp(8));
        previewNote.setBackground(Ui.rounded(0xCC0B1322, dp(10)));
        previewBox.addView(previewNote, new FrameLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        previewState = Ui.text(this, "● SCANSIONE ATTIVA — inquadra il codice", 11.5f, 0xFF0A1020, true);
        previewState.setGravity(Gravity.CENTER);
        previewState.setPadding(dp(12), dp(5), dp(12), dp(5));
        previewState.setBackground(Ui.rounded(0xFFF5B841, dp(20)));
        previewState.setVisibility(View.GONE);
        FrameLayout.LayoutParams pslp = new FrameLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pslp.setMargins(0, dp(8), 0, 0);
        previewBox.addView(previewState, pslp);

        // Pulsante anteriore Luce: accende/spegne la torcia manualmente, indipendentemente dalla scansione.
        torchButton = Ui.text(this, "Luce OFF", 11.5f, Ui.DIM, true);
        torchButton.setGravity(Gravity.CENTER);
        torchButton.setPadding(dp(11), dp(6), dp(11), dp(6));
        torchButton.setBackground(Ui.roundedStroke(0xCC0B1322, 0x553A4A6A, dp(1), dp(16)));
        torchButton.setClickable(true);
        torchButton.setFocusable(true);
        torchButton.setContentDescription("Luce spenta");
        torchButton.setOnClickListener(v -> toggleTorchFromUi());
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        tlp.setMargins(0, dp(8), dp(8), 0);
        previewBox.addView(torchButton, tlp);
        previewCard.addView(previewBox);
        LinearLayout.LayoutParams pcLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pcLp.setMargins(0, dp(12), 0, dp(8));
        root.addView(previewCard, pcLp);

        // ---- GRILLETTO: piccolo, sotto il mirino; attiva la scansione sulla stessa fotocamera del mirino ----
        // Ai lati due pulsanti rapidi che simulano la scansione dei codici a barre di configurazione:
        //  - "Invia al PC" = %%SpecCode16 (Carica tutti i codici)
        //  - "Cancella memoria" = %%SpecCode18 (Cancella tutti i codici)
        FrameLayout triggerHolder = new FrameLayout(this);
        triggerHolder.setLayoutParams(Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(96)));
        trigger = new TriggerButton(this);
        trigger.setCompact(true);
        triggerHolder.addView(trigger, new FrameLayout.LayoutParams(dp(88), dp(88), Gravity.CENTER));
        trigger.setOnClickListener(v -> toggleScan());

        int sideBtnW = Math.max(dp(84), (contentW - dp(88)) / 2 - dp(6));
        int sideBtnH = dp(58);

        TextView sendBtn = Ui.text(this, "Invia\nal PC", 11.5f, Ui.GREEN, true);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setPadding(dp(4), dp(6), dp(4), dp(6));
        sendBtn.setBackground(Ui.roundedStroke(Ui.PANEL_2, 0x8035D07F, dp(1), dp(12)));
        sendBtn.setClickable(true);
        sendBtn.setFocusable(true);
        sendBtn.setContentDescription("Invia al PC (Carica tutti i codici)");
        sendBtn.setOnClickListener(v -> simulateCommandScan("%%SpecCode16"));
        FrameLayout.LayoutParams sendLp = new FrameLayout.LayoutParams(sideBtnW, sideBtnH, Gravity.START | Gravity.CENTER_VERTICAL);
        triggerHolder.addView(sendBtn, sendLp);

        TextView clearBtn = Ui.text(this, "Cancella\nmemoria", 11.5f, Ui.RED, true);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setPadding(dp(4), dp(6), dp(4), dp(6));
        clearBtn.setBackground(Ui.roundedStroke(Ui.PANEL_2, 0x99FF6B6B, dp(1), dp(12)));
        clearBtn.setClickable(true);
        clearBtn.setFocusable(true);
        clearBtn.setContentDescription("Cancella memoria (Cancella tutti i codici)");
        clearBtn.setOnClickListener(v -> simulateCommandScan("%%SpecCode18"));
        FrameLayout.LayoutParams clearLp = new FrameLayout.LayoutParams(sideBtnW, sideBtnH, Gravity.END | Gravity.CENTER_VERTICAL);
        triggerHolder.addView(clearBtn, clearLp);

        root.addView(triggerHolder);
        triggerHint = Ui.text(this, "", 12f, Ui.MUTED, false);
        triggerHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams thLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        thLp.setMargins(0, dp(2), 0, dp(2));
        root.addView(triggerHint, thLp);

        // ---- chip modalità (Tempo reale / Memorizzazione): tocca per cambiare, funziona anche senza collegamento ----
        modeChip = Ui.text(this, "Modalità: …", 12f, 0xFF0A1020, true);
        modeChip.setGravity(Gravity.CENTER);
        modeChip.setPadding(dp(14), dp(7), dp(14), dp(7));
        modeChip.setBackground(Ui.rounded(0xFFF5B841, dp(20)));
        modeChip.setClickable(true);
        modeChip.setFocusable(true);
        modeChip.setContentDescription("Cambia modalità");
        modeChip.setOnClickListener(v -> toggleModeFromUi());
        LinearLayout.LayoutParams mclp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mclp.gravity = Gravity.CENTER_HORIZONTAL;
        mclp.setMargins(0, dp(2), 0, dp(2));
        root.addView(modeChip, mclp);

        // ---- link alla sezione "Scanner avanzato": fotocamera ad alta risoluzione + SensitiveScanner ----
        TextView advLink = Ui.text(this, "🔍 Scanner avanzato — più sensibile ›", 12.5f, Ui.ORANGE, true);
        advLink.setGravity(Gravity.CENTER);
        advLink.setPadding(0, dp(6), 0, dp(4));
        advLink.setClickable(true);
        advLink.setFocusable(true);
        advLink.setContentDescription("Scanner avanzato");
        advLink.setOnClickListener(v -> openAdvancedScanner());
        LinearLayout.LayoutParams alLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alLp.setMargins(0, 0, 0, dp(10));
        root.addView(advLink, alLp);

        // ---- MEMORIA: elenco dei codici letti, con ✕ per rimuoverli singolarmente ----
        LinearLayout memCard = Ui.panel(this);
        LinearLayout memHead = Ui.row(this);
        memHead.addView(Ui.text(this, "MEMORIA", 12f, Ui.MUTED, true), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        memCount = Ui.text(this, "0 / " + TeraEngine.MEMORY_CAPACITY, 12f, Ui.ORANGE, true);
        memHead.addView(memCount);
        memCard.addView(memHead);
        memEmpty = Ui.text(this, "Nessun codice in memoria.", 12.5f, Ui.MUTED, false);
        memCard.addView(memEmpty, wrapWithTop(dp(6)));
        memList = Ui.column(this);
        memCard.addView(memList);
        LinearLayout.LayoutParams mcLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mcLp.setMargins(0, 0, 0, dp(12));
        root.addView(memCard, mcLp);

        // ---- CRONOLOGIA LETTURE: chiusa di default, si apre toccando il titolo ----
        LinearLayout histCard = Ui.panel(this);
        LinearLayout histHead = Ui.row(this);
        histHead.setClickable(true);
        histHead.setFocusable(true);
        histHead.setPadding(0, dp(2), 0, dp(2));
        histHead.setOnClickListener(v -> toggleHistory());
        histHead.addView(Ui.text(this, "CRONOLOGIA LETTURE", 12f, Ui.MUTED, true), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        historyHeaderCount = Ui.text(this, "(0)", 11.5f, Ui.DIM, true);
        histHead.addView(historyHeaderCount);
        historyChevron = Ui.text(this, "▸", 16f, Ui.ORANGE, true);
        historyChevron.setPadding(dp(8), 0, dp(2), 0);
        histHead.addView(historyChevron);
        histCard.addView(histHead);

        historyBody = Ui.column(this);
        historyBody.setVisibility(View.GONE);
        historyEmpty = Ui.text(this, "Nessuna lettura registrata.", 12.5f, Ui.MUTED, false);
        historyBody.addView(historyEmpty, wrapWithTop(dp(6)));
        historyList = Ui.column(this);
        historyBody.addView(historyList);
        TextView clearHist = Ui.text(this, "Pulisci cronologia", 12.5f, Ui.RED, true);
        clearHist.setPadding(0, dp(10), 0, dp(2));
        clearHist.setClickable(true);
        clearHist.setOnClickListener(v -> {
            history.clear();
            saveHistory();
            refreshHistoryCard();
        });
        historyBody.addView(clearHist);
        histCard.addView(historyBody);
        root.addView(histCard, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(scroll);
    }

    private LinearLayout.LayoutParams wrapWithTop(float topDp) {
        LinearLayout.LayoutParams lp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(topDp), 0, 0);
        return lp;
    }

    private void toggleHistory() {
        historyExpanded = !historyExpanded;
        refreshHistoryCard();
    }

    /* ==================== refresh ==================== */

    private void refreshAll() {
        updateLedBase();
        refreshHeader();
        refreshMemoryCard();
        refreshHistoryCard();
        refreshConnUi();
        refreshTorchUi();
    }

    private void updateLedBase() {
        if (led == null) return;
        if (pairingPending) {
            led.setBase(LED_BLUE, true, true);
            led.setContentDescription("Accoppiamento in corso");
        } else if (linkConnected) {
            led.setBase(LED_BLUE, false, true);
            led.setContentDescription("Collegato al ricevitore");
        } else {
            led.setBase(LED_IDLE, false, false);
            led.setContentDescription("Non collegato");
        }
    }

    private void refreshHeader() {
        batteryText.setText("🔋 " + engine.battery + "%");
        Settings s = engine.settings;
        String sub;
        if (pairingPending) sub = "Accoppiamento…";
        else if ("storage".equals(s.mode)) sub = "Memorizza in memoria";
        else sub = "Tocca per leggere";
        trigger.setSubtitle(sub);
        boolean storageMode = "storage".equals(s.mode);
        if (modeChip != null) {
            modeChip.setText(storageMode ? "Modalità: Memorizzazione ⇄" : "Modalità: Tempo reale ⇄");
            modeChip.setTextColor(storageMode ? 0xFF0A1020 : 0xFF062015);
            modeChip.setBackground(Ui.rounded(storageMode ? 0xFFF5B841 : 0xFF35D07F, dp(20)));
            modeChip.setContentDescription("Cambia modalità, attuale " + (storageMode ? "Memorizzazione" : "Tempo reale"));
        }
        refreshScanUi();
    }

    /**
     * Cambia modalità Tempo reale <-> Memorizzazione dal chip della schermata principale.
     * Passa dagli stessi codici di configurazione del manuale (%%SpecCode10 / %%SpecCode11), quindi
     * funziona sempre, anche quando il ricevitore non e' collegato.
     */
    private void toggleModeFromUi() {
        if ("storage".equals(engine.settings.mode)) simulateCommandScan("%%SpecCode10");
        else simulateCommandScan("%%SpecCode11");
    }

    /** Aggiorna mirino e testo in base allo stato: solo inquadratura (scanActive=false) oppure scansione attiva. */
    private void refreshScanUi() {
        Settings s = engine.settings;
        if (previewState != null) {
            if (scanActive && lockShown) {
                previewState.setVisibility(View.VISIBLE);
            } else if (scanActive) {
                previewState.setText("● SCANSIONE ATTIVA — inquadra il codice");
                previewState.setTextColor(0xFF0A1020);
                previewState.setBackground(Ui.rounded(0xFFF5B841, dp(20)));
                previewState.setVisibility(View.VISIBLE);
            } else {
                previewState.setVisibility(View.GONE);
            }
        }
        if (triggerHint != null) {
            if (scanActive) {
                triggerHint.setText(lockShown
                        ? "Codice agganciato: lo elaboro…"
                        : "Lettura in corso… inquadra il codice nel mirino; tocca il pulsante per annullare.");
            } else {
                triggerHint.setText("storage".equals(s.mode)
                        ? "Inquadra il codice nel mirino, poi tocca il pulsante: viene salvato in memoria (%%SpecCode16 per inviarlo al PC)."
                        : "Inquadra il codice nel mirino, poi tocca il pulsante: viene letto e inviato subito al PC.");
            }
        }
        if (previewOverlay != null) previewOverlay.invalidate();
    }

    /** Riquadro MEMORIA: elenco dei codici in memoria con la ✕ per rimuoverli singolarmente. */
    private void refreshMemoryCard() {
        memCount.setText(engine.memory.size() + " / " + TeraEngine.MEMORY_CAPACITY);
        memList.removeAllViews();
        if (engine.memory.isEmpty()) {
            memEmpty.setVisibility(View.VISIBLE);
            return;
        }
        memEmpty.setVisibility(View.GONE);
        // elenco dal piu' recente in cima: l'ultimo codice letto e' la prima riga
        int total = engine.memory.size();
        for (int pos = 0; pos < total; pos++) {
            final int index = total - 1 - pos;
            TeraEngine.Record rec = engine.memory.get(index);
            LinearLayout row = Ui.row(this);
            row.setBackground(Ui.roundedStroke(Ui.PANEL_3, 0x00000000, dp(1), dp(10)));
            row.setPadding(dp(10), dp(7), dp(4), dp(7));
            // toccando la riga si apre il dettaglio con l'interpretazione GS1/UDI (lotto, scadenza, prodotto...)
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> showMemoryRecordDialog(index));

            // Il numero a sinistra della riga e' la quantita' di articoli (AI 37 per GS1, oppure
            // la quantita' impostata nel dettaglio per i codici senza AI 37; default 1).
            String qtyText = String.valueOf(TeraEngine.effectiveQuantity(rec));
            TextView qtyView = Ui.mono(this, qtyText, 13.5f, Ui.ORANGE, true);
            qtyView.setGravity(Gravity.CENTER);
            qtyView.setContentDescription("Quantità " + qtyText + " articoli");
            row.addView(qtyView, Ui.lp(dp(36), LinearLayout.LayoutParams.WRAP_CONTENT));

            LinearLayout texts = Ui.column(this);
            TextView raw = Ui.mono(this, visibleCode(rec.raw), 13.5f, Ui.TEXT, true);
            raw.setSingleLine(true);
            raw.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(raw);
            String recDesc = engine.recordDescription(rec);
            if (!recDesc.trim().isEmpty()) {
                TextView desc = Ui.text(this, recDesc.trim(), 12.5f, Ui.TEXT, false);
                desc.setSingleLine(true);
                desc.setEllipsize(TextUtils.TruncateAt.END);
                texts.addView(desc);
            }
            TextView sub = Ui.text(this, formatTime(rec.time, "dd/MM HH:mm:ss") + " · " + TeraEngine.formatLabel(rec.format), 11f, Ui.MUTED, false);
            texts.addView(sub);
            row.addView(texts, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            final int displayNo = pos + 1;
            TextView remove = Ui.text(this, "✕", 17f, Ui.RED, true);
            remove.setGravity(Gravity.CENTER);
            remove.setPadding(dp(14), dp(6), dp(14), dp(6));
            remove.setClickable(true);
            remove.setFocusable(true);
            remove.setContentDescription("Rimuovi codice " + displayNo);
            remove.setOnClickListener(v -> removeMemoryRecord(index));
            row.addView(remove);

            LinearLayout.LayoutParams rlp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(0, dp(6), 0, 0);
            memList.addView(row, rlp);
        }
    }

    private void removeMemoryRecord(int index) {
        final TeraEngine.Record removed = index >= 0 && index < engine.memory.size() ? engine.memory.get(index) : null;
        if (engine.removeRecord(index)) {
            saveEngine();
            if (removed != null) {
                final String raw = removed.raw;
                final String fileName = PhotoEncoder.fileNameForCode(raw);
                boolean stillUsed = false;
                for (TeraEngine.Record r : engine.memory) {
                    if (fileName.equals(PhotoEncoder.fileNameForCode(r.raw))) {
                        stillUsed = true;
                        break;
                    }
                }
                if (!stillUsed) {
                    new Thread(() -> {
                        PhotoStore.deleteInternal(MainActivity.this, raw);
                        try {
                            PhotoStore.deleteLocal(MainActivity.this, raw);
                        } catch (Exception ignored) {
                        }
                    }, "terad5100-photo-record-remove").start();
                }
            }
            feedback.vibrate(20);
            refreshMemoryCard();
        }
    }

    /** Cancella memoria: elimina anche le foto prodotto salvate sul dispositivo (interne e in Pictures/TeraD5100). */
    private void clearAllProductPhotos() {
        new Thread(() -> {
            PhotoStore.deleteAllInternal(MainActivity.this);
            PhotoStore.deleteAllLocal(MainActivity.this);
        }, "terad5100-photo-clear").start();
    }

    /** Riquadro CRONOLOGIA LETTURE: intestazione sempre visibile, elenco solo se espanso. */
    private void refreshHistoryCard() {
        historyHeaderCount.setText("(" + history.size() + ")");
        historyChevron.setText(historyExpanded ? "▾" : "▸");
        historyBody.setVisibility(historyExpanded ? View.VISIBLE : View.GONE);
        if (!historyExpanded) return;

        historyList.removeAllViews();
        historyEmpty.setVisibility(history.isEmpty() ? View.VISIBLE : View.GONE);
        int shown = Math.min(history.size(), 8);
        for (int i = 0; i < shown; i++) {
            LastRead r = history.get(i);
            historyList.addView(historyRow(formatTime(r.time, "HH:mm:ss"), r.status, r.raw, r.wireText));
        }
        if (history.size() > shown) {
            TextView more = Ui.text(this, "Vedi tutte le " + history.size() + " letture ▸", 12.5f, Ui.ORANGE, true);
            more.setPadding(0, dp(8), 0, 0);
            more.setClickable(true);
            more.setOnClickListener(v -> showHistoryDialog());
            historyList.addView(more);
        }
    }

    private View historyRow(String time, String status, String raw, String wire) {
        LinearLayout wrap = Ui.column(this);
        LinearLayout row = Ui.row(this);
        row.setPadding(dp(10), dp(7), dp(10), dp(7));
        row.setBackground(Ui.roundedStroke(Ui.PANEL_3, 0x00000000, dp(1), dp(9)));
        View dot = new View(this);
        int c = Ui.statusColor(status);
        dot.setBackground(Ui.rounded(c, dp(4)));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dlp.setMargins(0, 0, dp(8), 0);
        row.addView(dot, dlp);
        LinearLayout texts = Ui.column(this);
        TextView t1 = Ui.text(this, time + " · " + Ui.statusLabel(status), 11f, c, true);
        TextView t2 = Ui.mono(this, raw == null || raw.isEmpty() ? "—" : raw, 12.5f, Ui.TEXT, true);
        t2.setSingleLine(true);
        t2.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t1);
        texts.addView(t2);
        if (wire != null && !wire.isEmpty() && !"—".equals(wire)) {
            TextView t3 = Ui.mono(this, "→ " + wire.replace("\n", " ⏎ "), 11f, Ui.MUTED, false);
            t3.setSingleLine(true);
            t3.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(t3);
        }
        row.addView(texts, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(5), 0, 0);
        wrap.addView(row, lp);
        return wrap;
    }

    private static String formatTime(long ms, String pattern) {
        if (ms <= 0) return "";
        return new SimpleDateFormat(pattern, Locale.ITALY).format(new Date(ms));
    }

    /** Aggiorna lo stato nel dialogo di collegamento, se aperto (il LED in alto basta per il resto). */
    private void refreshConnUi() {
        if (connDialog != null && connDialog.isShowing() && connDialogStatus != null) refreshConnDialog();
    }

    /* ==================== lettura e trasmissione ==================== */

    /* ==================== sezione Scanner avanzato ==================== */

    /** Apre la sezione Scanner avanzato (attivita' a schermo intero con SensitiveScanner). */
    private void openAdvancedScanner() {
        if (advancedScanning) return;
        if (!hasCameraPermission()) {
            requireCameraPermission();
            showPreviewNote("Permesso fotocamera necessario per lo scanner avanzato.\nTocca qui per concederlo.");
            return;
        }
        advancedScanning = true;
        cancelLock();
        scanActive = false;
        decoder = null;
        previewActive = false;
        stopPreviewCamera(true);
        Intent i = new Intent(this, AdvancedScanActivity.class);
        List<String> fmts = TeraEngine.enabledZxingFormats(engine.settings);
        i.putExtra(AdvancedScanActivity.EXTRA_FORMATS, fmts.toArray(new String[0]));
        i.putExtra(AdvancedScanActivity.EXTRA_CODE128_DATA, engine.settings.sym("code128"));
        i.putExtra(AdvancedScanActivity.EXTRA_ALLOW_INVERTED, "both".equals(engine.settings.video) || engine.settings.mirrorAll);
        startActivityForResult(i, REQ_ADV_SCAN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PRODUCT_PHOTO) {
            handleProductPhotoResult(resultCode, data);
            return;
        }
        if (requestCode != REQ_ADV_SCAN) return;
        advancedScanning = false;
        if (resultCode == RESULT_OK && data != null) {
            String code = data.getStringExtra(AdvancedScanActivity.RESULT_CODE);
            String fmt = data.getStringExtra(AdvancedScanActivity.RESULT_FORMAT);
            if (code != null && !code.trim().isEmpty()) {
                onScanResult(code, fmt == null ? "" : fmt);
            }
        }
    }

    private void handleProductPhotoResult(int resultCode, Intent data) {
        final PhotoSection section = pendingPhotoSection;
        final String raw = pendingPhotoRaw == null ? "" : pendingPhotoRaw;
        final String photoDescription = pendingPhotoDescription == null ? "" : pendingPhotoDescription;
        pendingPhotoSection = null;
        pendingPhotoRaw = "";
        pendingPhotoDescription = "";
        if (section == null) return;
        if (resultCode != RESULT_OK || data == null) {
            applyPhotoSectionState(section);
            section.status.setTextColor(Ui.MUTED);
            section.status.setText("Scatto foto annullato.");
            return;
        }
        final String dataUrl = data.getStringExtra(ProductPhotoActivity.EXTRA_DATA_URL);
        if (dataUrl == null || dataUrl.isEmpty()) {
            applyPhotoSectionState(section);
            section.status.setTextColor(Ui.RED);
            section.status.setText("Foto non riuscita: immagine mancante.");
            return;
        }
        section.status.setTextColor(Ui.MUTED);
        section.status.setText("Foto acquisita...");
        // Copia interna per mostrare l'anteprima nel dettaglio (anche se l'invio al PC fallisce).
        new Thread(() -> {
            try {
                PhotoStore.saveInternal(MainActivity.this, raw, dataUrl);
            } catch (Exception e) {
                final String err = e.getMessage() == null ? "errore sconosciuto" : e.getMessage();
                runOnUiThread(() -> {
                    applyPhotoSectionState(section);
                    section.status.setTextColor(Ui.RED);
                    section.status.setText("Salvataggio foto non riuscito: " + err);
                });
                return;
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                applyPhotoSectionState(section);
                if (section.removeBtn != null) section.removeBtn.setEnabled(false);
                if ("storage".equals(engine.settings.mode)) {
                    // Modalita' memorizzazione: la foto resta sul telefono in locale.
                    section.status.setTextColor(Ui.MUTED);
                    section.status.setText("Memorizzazione: salvataggio foto in locale...");
                    saveProductPhotoLocally(raw, dataUrl, section, "Memorizzazione: ");
                } else {
                    section.status.setTextColor(Ui.MUTED);
                    section.status.setText("Invio foto a CRI Magazzino...");
                    uploadProductPhoto(raw, dataUrl, false, section, photoDescription);
                }
            });
        }, "terad5100-photo-internal").start();
    }

    /**
     * Il pulsante GRILLETTO attiva/disattiva la lettura sulla STESSA fotocamera del mirino:
     * nessuna riapertura, stesso preview e stesso zoom/inquadratura. Da spenta il mirino e' solo
     * un'anteprima per posizionare il dispositivo e non decodifica nulla.
     */
    private void toggleScan() {
        if (!hasCameraPermission()) {
            requireCameraPermission();
            return;
        }
        if (previewCamera == null) {
            showPreviewNote("Fotocamera non ancora pronta…\nTocca qui per riprovare.");
            if (previewActive) startPreviewCamera();
            return;
        }
        if (scanActive) {
            cancelLock();
            scanActive = false;
            decoder = null;
            refreshScanUi();
            return;
        }
        cancelLock();
        decoder = null;
        scanAttempts = 0;
        lastDecodeAt = 0;
        scanActive = true;
        lastFocusAt = 0;
        if (previewHandler != null) {
            previewHandler.post(this::triggerAutoFocus);
        }
        feedback.vibrate(15);
        refreshScanUi();
    }

    /** Annulla un aggancio in corso (o gia' mostrato) e toglie il riquadro verde. */
    private void cancelLock() {
        if (lockCommit != null) {
            ui.removeCallbacks(lockCommit);
            lockCommit = null;
        }
        lockPending = false;
        lockShown = false;
        lockPoints = null;
        if (previewOverlay != null) previewOverlay.invalidate();
    }

    /** Pulsante anteriore Luce: accende/spegne manualmente la torcia. */
    private void toggleTorchFromUi() {
        if (!hasCameraPermission()) {
            requireCameraPermission();
            return;
        }
        if (previewCamera == null) {
            showPreviewNote("Fotocamera non ancora pronta.\nTocca qui per riprovare.");
            if (previewActive) startPreviewCamera();
            return;
        }
        if (!torchSupported) {
            Toast.makeText(this, "Luce non disponibile su questo dispositivo.", Toast.LENGTH_SHORT).show();
            refreshTorchUi();
            return;
        }
        if (previewHandler != null) {
            previewHandler.post(() -> {
                boolean next = !torchOn;
                setTorchOnThread(next);
                runOnUiThread(this::refreshTorchUi);
            });
            feedback.vibrate(10);
        }
    }

    /** Aggiorna testo/colore del pulsante Luce in base allo stato della torcia. */
    private void refreshTorchUi() {
        if (torchButton == null) return;
        boolean on = torchSupported && torchOn;
        torchButton.setText(on ? "Luce ON" : "Luce OFF");
        torchButton.setContentDescription(on ? "Luce accesa" : "Luce spenta");
        if (torchSupported) {
            torchButton.setTextColor(on ? 0xFF0A1020 : Ui.AMBER);
            torchButton.setBackground(on
                    ? Ui.rounded(0xFFF5B841, dp(16))
                    : Ui.roundedStroke(0xCC0B1322, 0x80F5B841, dp(1), dp(16)));
            torchButton.setAlpha(1f);
        } else {
            torchButton.setTextColor(Ui.DIM);
            torchButton.setBackground(Ui.roundedStroke(0xCC0B1322, 0x553A4A6A, dp(1), dp(16)));
            torchButton.setAlpha(0.62f);
        }
    }

    /** Accende/spegne la torcia sulla stessa fotocamera (eseguito sul thread della fotocamera). */
    private void setTorchOnThread(boolean on) {
        Camera c = previewCamera;
        if (c == null) return;
        if (on && !torchSupported) return;
        if (torchOn == on) return;
        try {
            Camera.Parameters p = c.getParameters();
            p.setFlashMode(on ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
            c.setParameters(p);
            torchOn = on;
            android.util.Log.d("TeraD5100", on ? "Torcia accesa" : "Torcia spenta");
        } catch (Exception e) {
            android.util.Log.w("TeraD5100", "Torcia non disponibile: " + e.getMessage());
        }
    }

    /** Richiede una messa a fuoco (all'avvio della scansione e periodicamente durante la lettura). */
    private void triggerAutoFocus() {
        Camera c = previewCamera;
        if (c == null) return;
        try {
            c.cancelAutoFocus();
        } catch (Exception ignored) {
        }
        try {
            c.autoFocus(new Camera.AutoFocusCallback() {
                @Override
                public void onAutoFocus(boolean success, Camera camera) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    /** Nome breve del formato per la pillola di aggancio. */
    private static String formatLabel(String fmt) {
        if (fmt == null) return "Codice";
        switch (fmt) {
            case "QR_CODE": return "QR";
            case "DATA_MATRIX": return "Data Matrix";
            case "CODE_128": return "Code 128";
            case "CODE_39": return "Code 39";
            case "CODE_93": return "Code 93";
            case "EAN_13": return "EAN-13";
            case "EAN_8": return "EAN-8";
            case "UPC_A": return "UPC-A";
            case "UPC_E": return "UPC-E";
            case "PDF_417": return "PDF417";
            case "AZTEC": return "Aztec";
            case "ITF": return "ITF";
            case "CODABAR": return "Codabar";
            default: return fmt.replace('_', ' ');
        }
    }

    /**
     * Converte i punti normalizzati del frame fotocamera (u/W, v/H) nelle coordinate normalizzate
     * del preview mostrato a schermo, tenendo conto della rotazione di visualizzazione.
     */
    private float[] frameToDisplayNormalized(float[] fp) {
        if (fp == null || fp.length < 4) return null;
        float[] out = new float[fp.length];
        int disp = previewDisplayOrientation;
        for (int i = 0; i + 1 < fp.length; i += 2) {
            float u = fp[i];
            float v = fp[i + 1];
            float nx;
            float ny;
            switch (disp) {
                case 90:
                    nx = 1f - v;
                    ny = u;
                    break;
                case 270:
                    nx = v;
                    ny = 1f - u;
                    break;
                case 180:
                    nx = 1f - u;
                    ny = 1f - v;
                    break;
                default:
                    nx = u;
                    ny = v;
                    break;
            }
            out[i] = Math.max(0f, Math.min(1f, nx));
            out[i + 1] = Math.max(0f, Math.min(1f, ny));
        }
        return out;
    }

    /**
     * Codice riconosciuto durante la scansione: per ~0,65 s il mirino lo "aggancia" mostrando il
     * riquadro verde attorno al codice e la pillola verde con formato e codice; poi lo elabora.
     */
    private void onCodeLocked(final String code, final String format, float[] framePts) {
        if (!scanActive || lockShown) return;
        lockShown = true;
        lockPoints = frameToDisplayNormalized(framePts);
        String label = formatLabel(format);
        String preview = code.replace("\u001d", "").replace('\n', ' ').replace('\r', ' ');
        if (preview.length() > 26) preview = preview.substring(0, 26) + "…";
        if (previewState != null) {
            previewState.setText("✓ " + label + " agganciato" + (preview.isEmpty() ? "" : " · " + preview));
            previewState.setTextColor(0xFF062015);
            previewState.setBackground(Ui.rounded(0xFF35D07F, dp(20)));
            previewState.setVisibility(View.VISIBLE);
        }
        if (previewOverlay != null) previewOverlay.invalidate();
        if (triggerHint != null) triggerHint.setText("Codice agganciato: lo elaboro…");
        feedback.vibrate(25);
        lockCommit = () -> {
            lockCommit = null;
            onCodeRead(code, format);
        };
        ui.postDelayed(lockCommit, LOCK_SHOW_MS);
    }

    /** Codice letto durante la scansione attiva: elabora il codice e torna al mirino in sola anteprima. */
    private void onCodeRead(String code, String format) {
        if (!scanActive) return;
        if (lockCommit != null) {
            ui.removeCallbacks(lockCommit);
            lockCommit = null;
        }
        lockPending = false;
        lockShown = false;
        lockPoints = null;
        scanActive = false;
        decoder = null;
        refreshScanUi();
        onScanResult(code, format);
    }

    /** Simula la scansione del codice di configurazione indicato (es. %%SpecCode16 / %%SpecCode18). */
    private void simulateCommandScan(String code) {
        lastManualCode = code;
        onScanResult(code, "MANUAL");
    }

    private void onScanResult(String code, String format) {
        Outcome o = engine.process(new Input(code, format, System.currentTimeMillis()));
        if (o.memoryCleared) clearAllProductPhotos();
        saveEngine();
        handleOutcome(o);
    }

    private void handleOutcome(Outcome o) {
        if (!o.awaitingAck) {
            last = buildLastRead(o);
            saveLast();
            addHistory(last);
            refreshAll();
            applyFeedback(o);
            if (o.pairingStarted) onPairingStarted();
            return;
        }
        // in attesa di trasmissione al ricevitore
        final String id = "tx" + (++txCounter);
        final PendingTx p = new PendingTx();
        p.id = id;
        p.outcome = o;
        p.timeout = () -> {
            PendingTx still = pendingTx.remove(id);
            if (still != null) finishOutcome(o, false);
        };
        pendingTx.put(id, p);
        last = buildLastRead(o);
        if (!link.isConnected() || !sendOutcome(id, o)) {
            pendingTx.remove(id);
            finishOutcome(o, false);
            return;
        }
        // Attesa ack proporzionale alla lunghezza del batch: il ricevitore digita i codici con una
        // piccola pausa tra i caratteri, quindi lotti grandi richiedono piu' di ACK_TIMEOUT_MS.
        long timeoutMs = ACK_TIMEOUT_MS;
        if (o.items != null) {
            int chars = 0;
            for (WireItem w : o.items) chars += (w.wire == null ? 0 : w.wire.length()) * TeraEngine.transmissionCopies(w);
            timeoutMs = Math.max(ACK_TIMEOUT_MS, 1500L + chars * 12L);
        }
        ui.postDelayed(p.timeout, timeoutMs);
    }

    private boolean sendOutcome(String id, Outcome o) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("v", 1);
        m.put("id", id);
        m.put("ts", o.time);
        if (o.items != null) {
            m.put("type", "batch");
            m.put("source", "memory");
            m.put("iface", engine.settings.iface);
            List<Object> items = new ArrayList<Object>();
            for (WireItem w : o.items) {
                int copies = TeraEngine.transmissionCopies(w);
                for (int c = 0; c < copies; c++) {
                    Map<String, Object> im = new LinkedHashMap<String, Object>();
                    im.put("format", w.format);
                    im.put("raw", w.raw);
                    im.put("wire", w.wire);
                    im.put("wireHex", TeraEngine.hexBytes(w.wire));
                    im.put("ts", w.time);
                    im.put("label", copies > 1 ? w.label + " (" + (c + 1) + "/" + copies + ")" : w.label);
                    items.add(im);
                }
            }
            m.put("items", items);
        } else {
            m.put("type", "scan");
            m.put("source", "data".equals(o.kind) ? "realtime" : "command");
            m.put("iface", engine.settings.iface);
            m.put("format", o.format);
            m.put("raw", o.raw);
            m.put("wire", o.wire);
            m.put("wireHex", TeraEngine.hexBytes(o.wire));
            m.put("command", o.commandLabel);
        }
        return link.send(m);
    }

    private void finishOutcome(Outcome o, boolean success) {
        int codesSent = 0;
        boolean isUpload = success && o.items != null;
        if (isUpload) {
            for (WireItem w : o.items) codesSent += TeraEngine.transmissionCopies(w);
        }
        engine.complete(o, success);
        saveEngine();
        last = buildLastRead(o);
        saveLast();
        addHistory(last);
        refreshAll();
        applyFeedback(o);
        // Dopo "Invia al PC"/"Carica tutti i codici" (ACK ricevuto) invia anche le foto associate in MEMORIA.
        if (isUpload) startBatchPhotoSync(codesSent);
    }

    private LastRead buildLastRead(Outcome o) {
        LastRead r = new LastRead();
        r.status = o.status;
        r.group = o.group == null ? "" : o.group;
        r.raw = visibleCode(o.raw);
        r.format = o.format == null ? "" : o.format;
        r.message = o.message == null ? "" : o.message;
        r.time = o.time;
        r.records = o.records;
        if (!o.commandLabel.isEmpty()) {
            r.label = o.commandLabel;
        } else if ("data".equals(o.kind)) {
            r.label = "Codice " + TeraEngine.formatLabel(o.format) + " → PC";
        } else if ("stored".equals(o.kind)) {
            r.label = "Codice memorizzato";
        } else if ("upload".equals(o.kind)) {
            r.label = "Carica tutti i codici";
        } else if ("ignored".equals(o.kind)) {
            r.label = "Lettura ignorata";
        } else {
            r.label = "Lettura";
        }
        if (o.items != null) {
            StringBuilder sb = new StringBuilder();
            int max = Math.min(8, o.items.size());
            for (int i = 0; i < max; i++) {
                WireItem w = o.items.get(i);
                if (i > 0) sb.append('\n');
                sb.append('[').append(i + 1).append("/").append(o.items.size()).append("] ").append(TeraEngine.escapeVisible(w.wire));
            }
            if (o.items.size() > max) sb.append("\n… e altri ").append(o.items.size() - max).append(" record");
            r.wireText = sb.toString();
            r.wireCaption = "CARICA TUTTI I CODICI (" + o.items.size() + " RECORD)";
            r.hexText = o.items.isEmpty() ? "" : "HEX [1] " + TeraEngine.hexBytes(o.items.get(0).wire);
        } else if (o.wire != null) {
            r.wireText = TeraEngine.escapeVisible(o.wire);
            r.wireCaption = "FORMA INVIATA AL PC";
            r.hexText = "HEX  " + TeraEngine.hexBytes(o.wire);
        } else {
            r.wireText = "— (nessuna trasmissione verso il PC)";
            r.wireCaption = "NESSUNA TRASMISSIONE";
            r.hexText = "";
        }
        return r;
    }

    private void addHistory(LastRead r) {
        if (r == null) return;
        LastRead copy = LastRead.fromMap(r.toMap());
        history.add(0, copy);
        while (history.size() > HISTORY_MAX) history.remove(history.size() - 1);
        saveHistory();
    }

    private void applyFeedback(Outcome o) {
        if (o == null || feedback == null) return;
        String beep = o.beep == null ? "none" : o.beep;
        feedback.play(beep, engine.settings.buzzer, o.vibrate);
        if (o.ledFlashes > 0) led.flash(Ui.GREEN, o.ledFlashes);
        if (o.ledBlueBlink && pairingPending) updateLedBase();
    }

    /* ==================== accoppiamento e link ==================== */

    private void onPairingStarted() {
        pairingPending = true;
        linkError = "";
        userDisconnected = false;
        refreshAll();
        if (link.isConnected()) {
            pairingSuccess();
            return;
        }
        if (!host.isEmpty()) {
            link.connect(host, port);
        } else {
            startDiscovery(true);
        }
    }

    private void pairingSuccess() {
        if (!pairingPending) return;
        pairingPending = false;
        engine.pairingActive = false;
        if (last != null && last.label.startsWith("Accoppiamento")) {
            last.message = "Accoppiamento riuscito: ricevitore «" + (receiverName.isEmpty() ? connectedHost : receiverName) + "» collegato (" + connectedHost + ":" + connectedPort + "). LED blu fisso, 2 bip di conferma.";
            last.status = "CONFIG";
            saveLast();
        }
        feedback.play("config", engine.settings.buzzer, false);
        refreshAll();
    }

    private void startDiscovery(final boolean auto) {
        if (discovering) return;
        discovering = true;
        new Thread(() -> {
            final List<LinkClient.Found> found = LinkClient.discover(LinkClient.DISCOVERY_PORT, 1400);
            ui.post(() -> {
                discovering = false;
                lastFound = found;
                if (connFoundBox != null) fillFoundBox();
                if (!found.isEmpty()) {
                    LinkClient.Found f = found.get(0);
                    if (auto || host.isEmpty() || pairingPending) {
                        host = f.host;
                        port = f.port;
                        saveEndpoint();
                        userDisconnected = false;
                        if (connHostEdit != null) {
                            connHostEdit.setText(host);
                            connPortEdit.setText(String.valueOf(port));
                        }
                        link.connect(host, port);
                    }
                } else {
                    linkError = "Nessun ricevitore trovato in rete";
                }
                refreshAll();
            });
        }, "terad5100-discover").start();
    }

    private void sendStatus() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("v", 1);
        m.put("type", "status");
        m.put("mode", engine.settings.mode);
        m.put("iface", engine.settings.iface);
        m.put("records", engine.memory.size());
        m.put("battery", engine.battery);
        m.put("config", engine.settings.quickSummary());
        link.send(m);
    }

    @Override
    public void onLinkConnecting(String h, int p) {
        linkConnecting = true;
        linkError = "";
        refreshAll();
    }

    @Override
    public void onLinkConnected(String h, int p, Map<String, Object> welcome) {
        linkConnecting = false;
        linkConnected = true;
        linkError = "";
        connectedHost = h;
        connectedPort = p;
        receiverName = MiniJson.str(welcome, "host", h);
        receiverHid = MiniJson.bool(welcome, "hid", true);
        userDisconnected = false;
        host = h;
        port = p;
        saveEndpoint();
        refreshAll();
        if (pairingPending) pairingSuccess();
        sendStatus();
    }

    @Override
    public void onLinkDisconnected(String reason) {
        linkConnecting = false;
        linkConnected = false;
        linkError = reason == null ? "" : reason;
        // tutte le trasmissioni in attesa falliscono (3 bip bassi + LED verde 3 volte)
        if (!pendingTx.isEmpty()) {
            List<PendingTx> list = new ArrayList<PendingTx>(pendingTx.values());
            pendingTx.clear();
            for (PendingTx p : list) {
                ui.removeCallbacks(p.timeout);
                finishOutcome(p.outcome, false);
            }
        }
        refreshAll();
    }

    @Override
    public void onLinkAck(String id, boolean ok, int count, boolean typed, String error) {
        PendingTx p = pendingTx.remove(id);
        if (p == null) return;
        ui.removeCallbacks(p.timeout);
        finishOutcome(p.outcome, ok);
    }

    /* ==================== mirino: anteprima fotocamera ==================== */

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void requireCameraPermission() {
        previewPermissionRequested = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_MAIN);
    }

    private void onPreviewBoxClick() {
        if (!hasCameraPermission()) {
            requireCameraPermission();
        } else if (previewCamera == null && previewActive) {
            startPreviewCamera();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_CAMERA_MAIN) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (previewNote != null) previewNote.setVisibility(View.GONE);
            startPreviewCamera();
        } else {
            showPreviewNote("Permesso fotocamera necessario per inquadrare i codici.\nTocca qui per concederlo.");
        }
    }

    private void showPreviewNote(String msg) {
        if (previewNote == null) return;
        previewNote.setText(msg);
        previewNote.setVisibility(View.VISIBLE);
    }

    private void ensurePreviewThread() {
        if (previewThread == null) {
            previewThread = new HandlerThread("terad5100-preview");
            previewThread.start();
            previewHandler = new Handler(previewThread.getLooper());
        }
    }

    private int findBackCameraId() {
        int count = Camera.getNumberOfCameras();
        Camera.CameraInfo info = new Camera.CameraInfo();
        for (int i = 0; i < count; i++) {
            Camera.getCameraInfo(i, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) return i;
        }
        return count > 0 ? 0 : -1;
    }

    /** Preferisce un formato 4:3 (stesso rapporto del mirino), altrimenti il piu' grande entro 1024 px. */
    private Camera.Size choosePreviewSize(List<Camera.Size> sizes) {
        Camera.Size best43 = null;
        Camera.Size bestAny = null;
        long area43 = 0;
        long areaAny = 0;
        if (sizes == null) return null;
        for (Camera.Size s : sizes) {
            int max = Math.max(s.width, s.height);
            if (max > 1024) continue;
            long area = (long) s.width * (long) s.height;
            double ratio = (double) s.width / (double) s.height;
            if (Math.abs(ratio - 4.0 / 3.0) < 0.06 && area > area43) {
                area43 = area;
                best43 = s;
            }
            if (max <= 1024 && area > areaAny) {
                areaAny = area;
                bestAny = s;
            }
        }
        if (best43 != null) return best43;
        if (bestAny != null) return bestAny;
        return sizes.get(0);
    }

    private int previewDisplayOrientationFor(int camId) {
        Camera.CameraInfo info = new Camera.CameraInfo();
        Camera.getCameraInfo(camId, info);
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        int degrees;
        switch (rotation) {
            case Surface.ROTATION_90: degrees = 90; break;
            case Surface.ROTATION_180: degrees = 180; break;
            case Surface.ROTATION_270: degrees = 270; break;
            default: degrees = 0; break;
        }
        if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
            int result = (info.orientation + degrees) % 360;
            return (360 - result) % 360;
        }
        return (info.orientation - degrees + 360) % 360;
    }

    private void startPreviewCamera() {
        if (!previewActive || !previewSurfaceReady || !hasCameraPermission() || previewCamera != null) return;
        ensurePreviewThread();
        if (previewHandler != null) previewHandler.post(this::openPreviewCameraOnThread);
    }

    private void openPreviewCameraOnThread() {
        if (!previewActive || previewCamera != null || previewHolder == null) return;
        Camera c = null;
        try {
            int id = findBackCameraId();
            if (id < 0) throw new IOException("Nessuna fotocamera disponibile");
            c = Camera.open(id);
            Camera.Parameters p = c.getParameters();
            Camera.Size size = choosePreviewSize(p.getSupportedPreviewSizes());
            if (size != null) {
                previewW = size.width;
                previewH = size.height;
                p.setPreviewSize(previewW, previewH);
            }
            p.setPreviewFormat(ImageFormat.NV21);
            List<String> focusModes = p.getSupportedFocusModes();
            String chosenFocus = "default";
            if (focusModes != null) {
                // CONTINUOUS_VIDEO per primo: continua a rifocalizzare durante la scansione
                if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
                    chosenFocus = "continuous-video";
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                    chosenFocus = "continuous-picture";
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                    chosenFocus = "auto";
                }
            }
            // Zoom 1,5x SEMPRE attivo: si sceglie l'indice il cui rapporto e' piu' vicino a 150 (1,5x)
            zoomValue = 0;
            int maxZoom = 0;
            int zoomRatio = 100;
            if (p.isZoomSupported()) {
                maxZoom = p.getMaxZoom();
                if (maxZoom > 0) {
                    List<Integer> ratios = p.getZoomRatios();
                    if (ratios != null && ratios.size() > maxZoom) {
                        int best = 0;
                        int bestDiff = Integer.MAX_VALUE;
                        for (int zi = 0; zi <= maxZoom; zi++) {
                            int diff = Math.abs(ratios.get(zi) - 150);
                            if (diff < bestDiff) {
                                bestDiff = diff;
                                best = zi;
                            }
                        }
                        zoomValue = best;
                        zoomRatio = ratios.get(best);
                    } else {
                        zoomValue = Math.min(50, maxZoom); // 50 = 1,5x
                        zoomRatio = 100 + zoomValue;
                    }
                    p.setZoom(zoomValue);
                }
            }
            List<String> flashModes = p.getSupportedFlashModes();
            torchSupported = flashModes != null
                    && flashModes.contains(Camera.Parameters.FLASH_MODE_TORCH)
                    && flashModes.contains(Camera.Parameters.FLASH_MODE_OFF);
            torchOn = false;
            // Niente SCENE_MODE_BARCODE: su alcuni dispositivi impedisce di accendere la torcia
            // (FLASH_MODE_TORCH) e blocca il fuoco; zoom, focus continuo e torcia sono gestiti da noi.
            c.setParameters(p);
            android.util.Log.d("TeraD5100", "Mirino: " + previewW + "x" + previewH + " NV21, zoom=" + zoomValue + "/" + maxZoom
                    + " (x" + String.format(Locale.ITALY, "%.2f", zoomRatio / 100f) + "), focus=" + chosenFocus
                    + ", torcia=" + torchSupported);
            int disp = previewDisplayOrientationFor(id);
            previewDisplayOrientation = disp;
            buildRotationOrder(rotationDirFromDisplay(disp));
            c.setDisplayOrientation(disp);
            c.setPreviewDisplay(previewHolder);
            previewCamera = c;
            if (previewW > 0 && previewH > 0) {
                int bufSize = previewW * previewH * ImageFormat.getBitsPerPixel(ImageFormat.NV21) / 8;
                c.addCallbackBuffer(new byte[bufSize]);
                c.setPreviewCallbackWithBuffer(previewCallback);
            }
            c.startPreview();
            runOnUiThread(() -> {
                if (previewNote != null) previewNote.setVisibility(View.GONE);
                refreshTorchUi();
            });
        } catch (Exception e) {
            if (previewCamera == c) previewCamera = null;
            if (c != null) {
                try {
                    c.release();
                } catch (Exception ignored) {
                }
            }
            final String msg = e.getMessage() == null ? "errore sconosciuto" : e.getMessage();
            runOnUiThread(() -> showPreviewNote("Fotocamera non disponibile (" + msg + ").\nTocca qui per riprovare."));
        }
    }

    /** Ferma e rilascia la fotocamera del mirino. Con wait=true attende il rilascio (prima di aprire ScanActivity). */
    private void stopPreviewCamera(boolean wait) {
        Handler h = previewHandler;
        if (h == null) return;
        if (wait) {
            final CountDownLatch latch = new CountDownLatch(1);
            boolean posted = h.post(() -> {
                try {
                    releasePreviewCameraOnThread();
                } finally {
                    latch.countDown();
                }
            });
            if (posted) {
                try {
                    latch.await(1500, TimeUnit.MILLISECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        } else {
            h.post(this::releasePreviewCameraOnThread);
        }
    }

    private void releasePreviewCameraOnThread() {
        Camera c = previewCamera;
        previewCamera = null;
        torchOn = false;
        runOnUiThread(this::refreshTorchUi);
        if (c != null) {
            try {
                c.setPreviewCallbackWithBuffer(null);
            } catch (Exception ignored) {
            }
            try {
                c.stopPreview();
            } catch (Exception ignored) {
            }
            try {
                c.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static int rotationDirFromDisplay(int disp) {
        switch (disp) {
            case 90: return 1;
            case 270: return -1;
            case 180: return 2;
            default: return 0;
        }
    }

    /** Ordine di tentativo delle rotazioni: prima quella calcolata, poi le altre come ripiego. */
    private void buildRotationOrder(int primary) {
        int[] candidates = {primary, 1, -1, 0, 2};
        int idx = 0;
        boolean[] used = new boolean[4];
        for (int c : candidates) {
            if (idx >= 4) break;
            int key = c == 1 ? 1 : (c == -1 ? 2 : (c == 2 ? 3 : 0));
            if (used[key]) continue;
            used[key] = true;
            rotationOrder[idx++] = c;
        }
    }

    /**
     * Frame del mirino. Se la scansione NON e' attiva il frame viene restituito subito senza alcuna
     * decodifica (il mirino serve solo a inquadrare). Con scanActive=true i frame vengono decodificati
     * con ZXing sulla stessa fotocamera, senza riaprirla.
     */
    private final Camera.PreviewCallback previewCallback = new Camera.PreviewCallback() {
        @Override
        public void onPreviewFrame(byte[] data, Camera cam) {
            if (data == null) return;
            try {
                if (previewActive && scanActive && !lockPending && !lockShown && cam != null && previewW > 0 && previewH > 0) {
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastFocusAt >= 3000L) {
                        lastFocusAt = now;
                        Handler h = previewHandler;
                        if (h != null) h.post(() -> triggerAutoFocus());
                    }
                    if (now - lastDecodeAt >= 60L) {
                        lastDecodeAt = now;
                        BarcodeDecoder dcd = decoder;
                        if (dcd == null) {
                            dcd = new BarcodeDecoder(TeraEngine.enabledZxingFormats(engine.settings),
                                    "both".equals(engine.settings.video) || engine.settings.mirrorAll);
                            decoder = dcd;
                        }
                        // 3 frame su 4 usano la rotazione primaria (quella del display), cosi' la lettura
                        // e' piu' rapida e stabile; ogni 4° frame si prova una rotazione di ripiego.
                        int dir;
                        if (scanAttempts % 4 == 3) {
                            dir = rotationOrder[1 + ((scanAttempts / 4) % 3)];
                        } else {
                            dir = rotationOrder[0];
                        }
                        scanAttempts++;
                        BarcodeDecoder.Decoded d;
                        long t0 = SystemClock.elapsedRealtime();
                        synchronized (dcd) {
                            d = dcd.decodeNv21(data, previewW, previewH, dir);
                        }
                        long ms = SystemClock.elapsedRealtime() - t0;
                        if (d != null || scanAttempts <= 3 || scanAttempts % 20 == 0) {
                            android.util.Log.d("TeraD5100", "Scan #" + scanAttempts + " rot=" + dir + " " + previewW + "x" + previewH
                                    + " in " + ms + " ms -> " + (d == null ? "nessun codice" : ("letto [" + d.format + "] " + d.text)));
                        }
                        if (d != null && d.text != null && !d.text.trim().isEmpty()) {
                            String code = d.text.replaceAll("[\\r\\n]+$", "");
                            String fmt = d.format == null ? "" : d.format;
                            boolean code128Disabled = "CODE_128".equals(fmt) && !engine.settings.sym("code128") && !TeraEngine.isProgrammingCode(code);
                            if (!code128Disabled) {
                                lockPending = true;
                                final String fCode = code;
                                final String fFmt = fmt;
                                final float[] fPts = d.framePoints;
                                runOnUiThread(() -> onCodeLocked(fCode, fFmt, fPts));
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                try {
                    if (cam != null) cam.addCallbackBuffer(data);
                } catch (Exception ignored) {
                }
            }
        }
    };

    /** Mirino disegnato sopra l'anteprima: angoli arancioni e linea di scansione animata. */
    private final class PreviewOverlayView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        PreviewOverlayView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w == 0 || h == 0) return;
            float rw = w;
            float rh = rw * 0.75f;
            if (rh > h) {
                rh = h;
                rw = h * 4f / 3f;
            }
            float left = (w - rw) / 2f;
            float top = (h - rh) / 2f;
            rect.set(left, top, left + rw, top + rh);

            // barre laterali scure (il mirino e' 4:3, centrato)
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF05090F);
            if (rect.left > 0) {
                canvas.drawRect(0, 0, rect.left, h, paint);
                canvas.drawRect(rect.right, 0, w, h, paint);
            }

            // angoli arancioni
            float c = dp(24);
            float o = dp(5);
            float l = rect.left + o;
            float t = rect.top + o;
            float rr = rect.right - o;
            float b = rect.bottom - o;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3.2f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFFF26A2E);
            canvas.drawLine(l, t + c, l, t, paint);
            canvas.drawLine(l, t, l + c, t, paint);
            canvas.drawLine(rr - c, t, rr, t, paint);
            canvas.drawLine(rr, t, rr, t + c, paint);
            canvas.drawLine(rr, b - c, rr, b, paint);
            canvas.drawLine(rr, b, rr - c, b, paint);
            canvas.drawLine(l + c, b, l, b, paint);
            canvas.drawLine(l, b, l, b - c, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);

            // linea di scansione animata SOLO quando la lettura e' attiva: il mirino da solo non scansiona
            if (scanActive) {
                if (lockShown) {
                    drawLockHighlight(canvas, paint, rect);
                } else {
                    float phase = (SystemClock.uptimeMillis() % 2000L) / 2000f;
                    float y = rect.top + dp(10) + (rect.height() - dp(20)) * (phase < 0.5f ? phase * 2f : (1f - phase) * 2f);
                    paint.setStrokeWidth(dp(2.4f));
                    paint.setColor(0xFFF26A2E);
                    canvas.drawLine(rect.left + dp(16), y, rect.right - dp(16), y, paint);
                    postInvalidateOnAnimation();
                }
            }
        }

        /**
         * Riquadro verde attorno al codice agganciato. Usa i punti forniti da ZXing (3 finder
         * pattern del QR -> quadrilatero, 2 estremi dei codici lineari -> rettangolo) mappati sul
         * preview; se non disponibili disegna un riquadro al centro del mirino.
         */
        private void drawLockHighlight(Canvas canvas, Paint pnt, RectF r) {
            float[] pts = lockPoints;
            float[] poly = null;
            if (pts != null && pts.length >= 4) {
                int n = Math.min(4, pts.length / 2);
                float[] px = new float[n];
                float[] py = new float[n];
                for (int i = 0; i < n; i++) {
                    px[i] = r.left + pts[i * 2] * r.width();
                    py[i] = r.top + pts[i * 2 + 1] * r.height();
                }
                if (n == 2) {
                    float pad = dp(20);
                    float l = Math.max(r.left + dp(4), Math.min(px[0], px[1]) - pad);
                    float rr = Math.min(r.right - dp(4), Math.max(px[0], px[1]) + pad);
                    float t = Math.max(r.top + dp(4), Math.min(py[0], py[1]) - pad);
                    float b = Math.min(r.bottom - dp(4), Math.max(py[0], py[1]) + pad);
                    poly = new float[]{l, t, rr, t, rr, b, l, b};
                } else if (n == 3) {
                    // 3 finder pattern del QR: vertice ad angolo retto = opposto al lato piu' lungo
                    float d01 = dist2(px[0], py[0], px[1], py[1]);
                    float d12 = dist2(px[1], py[1], px[2], py[2]);
                    float d20 = dist2(px[2], py[2], px[0], py[0]);
                    int a;
                    int b;
                    int c;
                    if (d01 >= d12 && d01 >= d20) {
                        a = 0; b = 1; c = 2;
                    } else if (d12 >= d01 && d12 >= d20) {
                        a = 1; b = 2; c = 0;
                    } else {
                        a = 2; b = 0; c = 1;
                    }
                    poly = new float[]{px[a], py[a], px[c], py[c], px[b], py[b],
                            px[a] + px[b] - px[c], py[a] + py[b] - py[c]};
                } else {
                    // 4 punti (QR con alignment pattern, Data Matrix, ...): ordine ciclico attorno al centro
                    float ccx = (px[0] + px[1] + px[2] + px[3]) / 4f;
                    float ccy = (py[0] + py[1] + py[2] + py[3]) / 4f;
                    float[] ang = new float[4];
                    for (int i = 0; i < 4; i++) ang[i] = (float) Math.atan2(py[i] - ccy, px[i] - ccx);
                    int[] ord = {0, 1, 2, 3};
                    for (int i = 0; i < 4; i++) {
                        for (int j = i + 1; j < 4; j++) {
                            if (ang[ord[j]] < ang[ord[i]]) {
                                int t = ord[i];
                                ord[i] = ord[j];
                                ord[j] = t;
                            }
                        }
                    }
                    poly = new float[]{px[ord[0]], py[ord[0]], px[ord[1]], py[ord[1]],
                            px[ord[2]], py[ord[2]], px[ord[3]], py[ord[3]]};
                }
            }
            if (poly == null) {
                float l = r.left + r.width() * 0.24f;
                float rr = r.right - r.width() * 0.24f;
                float t = r.top + r.height() * 0.22f;
                float b = r.bottom - r.height() * 0.22f;
                poly = new float[]{l, t, rr, t, rr, b, l, b};
            }
            int n = poly.length / 2;
            float cx = 0;
            float cy = 0;
            for (int i = 0; i < n; i++) {
                cx += poly[i * 2];
                cy += poly[i * 2 + 1];
            }
            cx /= n;
            cy /= n;
            Path path = new Path();
            for (int i = 0; i < n; i++) {
                float x = cx + (poly[i * 2] - cx) * 1.14f;
                float y = cy + (poly[i * 2 + 1] - cy) * 1.14f;
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
            pnt.setStyle(Paint.Style.FILL);
            pnt.setColor(0x332EE59D);
            canvas.drawPath(path, pnt);
            pnt.setStyle(Paint.Style.STROKE);
            pnt.setStrokeJoin(Paint.Join.ROUND);
            pnt.setStrokeWidth(dp(9));
            pnt.setColor(0x552EE59D);
            canvas.drawPath(path, pnt);
            pnt.setStrokeWidth(dp(3.2f));
            pnt.setColor(0xFF2EE59D);
            canvas.drawPath(path, pnt);
            pnt.setStrokeJoin(Paint.Join.MITER);
        }

        private float dist2(float x1, float y1, float x2, float y2) {
            float dx = x1 - x2;
            float dy = y1 - y2;
            return dx * dx + dy * dy;
        }
    }

    /* ==================== menu a panino (☰) ==================== */

    private void showHamburgerMenu() {
        PopupMenu pm = new PopupMenu(this, menuButton);
        pm.getMenu().add(0, 1, 0, "Scanner avanzato");
        pm.getMenu().add(0, 2, 1, "Monitor");
        pm.getMenu().add(0, 3, 2, "Gestisci comunicazioni");
        pm.getMenu().add(0, 4, 3, "Impostazioni");
        pm.getMenu().add(0, 5, 4, "Simula lettura");
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    openAdvancedScanner();
                    return true;
                case 2:
                    showMonitorDialog();
                    return true;
                case 3:
                    showConnectionDialog();
                    return true;
                case 4:
                    showSettingsDialog();
                    return true;
                case 5:
                    showManualDialog();
                    return true;
                default:
                    return false;
            }
        });
        pm.show();
    }

    /** Monitor: quadro d'insieme dello stato dell'emulatore (modalita', collegamento, memoria, simbologie...). */
    private void showMonitorDialog() {
        Settings s = engine.settings;
        LinearLayout box = Ui.column(this);
        box.setPadding(dp(20), dp(6), dp(20), dp(10));

        addSettingsSection(box, "Collegamento");
        addSettingsRow(box, "Stato", pairingPending ? "accoppiamento in corso…"
                : (linkConnected ? "collegato · " + (receiverName.isEmpty() ? connectedHost : receiverName) + " (" + connectedHost + ":" + connectedPort + ")"
                : "non collegato" + (linkError.isEmpty() ? "" : " — " + linkError)),
                linkConnected ? Ui.GREEN : Ui.MUTED);
        addSettingsRow(box, "Canale di uscita", "usb-com".equals(s.iface) ? "USB-COM → COM virtuale"
                : ("2.4G → " + (receiverHid ? "tastiera HID" : "solo display")));
        addSettingsRow(box, "Batteria", engine.battery + "%");

        addSettingsSection(box, "Emulatore");
        addSettingsRow(box, "Modalità", Settings.describeValue("mode", s.mode), "storage".equals(s.mode) ? Ui.YELLOW : Ui.GREEN);
        addSettingsRow(box, "Memoria", engine.memory.size() + " / " + TeraEngine.MEMORY_CAPACITY + " codici");
        addSettingsRow(box, "Firmware", "Tera D5100 " + TeraEngine.FW_VERSION);
        addSettingsRow(box, "Interfaccia", Settings.describeValue("iface", s.iface));
        addSettingsRow(box, "Layout tastiera", s.layout + " · " + Settings.describeValue("layout", s.layout));
        addSettingsRow(box, "Terminatore", Settings.terminatorLabel(s.terminator) + "  →  " + TeraEngine.escapeVisible(engine.terminatorWire()));
        addSettingsRow(box, "Prefisso", s.prefix.isEmpty() ? "—" : TeraEngine.escapeVisible(s.prefix), s.prefix.isEmpty() ? Ui.MUTED : Ui.YELLOW);
        addSettingsRow(box, "Suffisso", s.suffix.isEmpty() ? "—" : TeraEngine.escapeVisible(s.suffix), s.suffix.isEmpty() ? Ui.MUTED : Ui.YELLOW);
        addSettingsRow(box, "Caratteri nascosti", (s.hideFirst == 0 && s.hideLast == 0) ? "—" : "primi " + s.hideFirst + " · ultimi " + s.hideLast);
        addSettingsRow(box, "Conversione", Settings.conversionLabel(s.conversion));
        addSettingsRow(box, "ID · GS · Timestamp", (s.codeId ? "ID On" : "ID Off") + " · GS " + (s.gs ? "On" : "Off") + " · " + Settings.timestampLabel(s.timestamp));
        addSettingsRow(box, "Escape set", String.valueOf(s.escapeSet) + " · " + EscapeChart.SET_NAMES[s.escapeSet]);
        addSettingsRow(box, "Cicalino · Vibrazione", Settings.buzzerLabel(s.buzzer) + " · " + (s.vibration ? "On" : "Off"));
        addSettingsRow(box, "Timer sonno", Settings.sleepLabel(s.sleep));
        addSettingsRow(box, "Scansione", ("sensor".equals(s.trigger) ? "Sensore" : "Manuale") + " · sens. " + Settings.sensitivityLabel(s.sensitivity) + " · " + s.readInterval + " ms");
        addSettingsRow(box, "Aimer · Luci", (s.aimer ? "On" : "Off") + " · " + (s.lights ? "On" : "Off"));
        addSettingsRow(box, "Video · Specchi", Settings.describeValue("video", s.video) + " · QR " + (s.mirrorQr ? "On" : "Off") + " · DM " + (s.mirrorDm ? "On" : "Off") + " · Tutte " + (s.mirrorAll ? "On" : "Off"));

        addSettingsSection(box, "Simbologie attive");
        int onCount = 0;
        StringBuilder act = new StringBuilder();
        for (int i = 0; i < Settings.SYM_KEYS.length; i++) {
            if (s.sym(Settings.SYM_KEYS[i])) {
                onCount++;
                if (act.length() > 0) act.append(", ");
                act.append(Settings.SYM_LABELS[i]);
            }
        }
        addSettingsRow(box, "Totale", onCount + " / " + Settings.SYM_KEYS.length);
        TextView list = Ui.text(this, act.length() == 0 ? "—" : act.toString(), 12f, Ui.TEXT, false);
        box.addView(list, wrapWithTop(dp(4)));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Monitor")
                .setView(sv)
                .setPositiveButton("Chiudi", null)
                .show();
    }

    /* ==================== dialoghi ==================== */

    private AlertDialog.Builder dialogBuilder() {
        return new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
    }

    private void showManualDialog() {
        final EditText input = new EditText(this);
        input.setText(lastManualCode);
        input.setHint("es. 8001234567890  oppure  %%SpecCode11");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.DIM);
        input.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(10)));
        input.setPadding(dp(12), dp(11), dp(12), dp(11));
        input.setSingleLine(true);
        input.setTypeface(Typeface.create("monospace", Typeface.NORMAL));

        LinearLayout box = Ui.column(this);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        box.addView(Ui.text(this, "Il codice viene elaborato come se fosse stato letto dal grilletto (formato MANUAL): utile per provare i codici di configurazione del manuale senza inquadrarli.", 12f, Ui.MUTED, false));
        LinearLayout.LayoutParams ilp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.setMargins(0, dp(10), 0, 0);
        box.addView(input, ilp);
        LinearLayout quick = Ui.row(this);
        quick.setPadding(0, dp(8), 0, 0);
        String[] samples = {"%%SpecCode11", "%%SpecCode16", "%%SpecCode17", "%%SpecCode10"};
        for (final String sample : samples) {
            TextView b = Ui.pill(this, sample.replace("%%SpecCode", "%%…"), Ui.ORANGE);
            b.setPadding(dp(9), dp(6), dp(9), dp(6));
            b.setClickable(true);
            b.setOnClickListener(v -> input.setText(sample));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.setMargins(0, 0, dp(6), 0);
            quick.addView(b, blp);
        }
        box.addView(quick);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Simula lettura di un codice")
                .setView(box)
                .setPositiveButton("Leggi", (dialog, which) -> {
                    String code = input.getText().toString();
                    if (code != null && !code.trim().isEmpty()) {
                        lastManualCode = code;
                        onScanResult(code, "MANUAL");
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
        input.requestFocus();
        input.setSelection(input.getText().length());
        if (getCurrentFocus() != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void showConnectionDialog() {
        LinearLayout box = Ui.column(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        connDialogStatus = Ui.text(this, "", 12.5f, Ui.MUTED, false);
        box.addView(connDialogStatus);

        LinearLayout fields = Ui.row(this);
        LinearLayout.LayoutParams flp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        flp.setMargins(0, dp(10), 0, 0);
        connHostEdit = new EditText(this);
        connHostEdit.setText(host);
        connHostEdit.setHint("IP del PC (es. 192.168.1.50)");
        connHostEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        styleEdit(connHostEdit);
        connPortEdit = new EditText(this);
        connPortEdit.setText(String.valueOf(port));
        connPortEdit.setHint("Porta");
        connPortEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        styleEdit(connPortEdit);
        fields.addView(connHostEdit, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.setMargins(dp(8), 0, 0, 0);
        fields.addView(connPortEdit, plp);
        box.addView(fields, flp);

        LinearLayout buttons = Ui.row(this);
        LinearLayout.LayoutParams blp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.setMargins(0, dp(10), 0, 0);
        TextView search = Ui.outlineButton(this, "Cerca in rete", Ui.TEXT);
        search.setOnClickListener(v -> startDiscovery(false));
        TextView connect = Ui.button(this, "Collega", Ui.ORANGE, 0xFFFFFFFF);
        connect.setOnClickListener(v -> {
            String h = connHostEdit.getText().toString().trim();
            int p = parsePort(connPortEdit.getText().toString());
            if (h.isEmpty()) {
                connDialogStatus.setText("Inserisci l'indirizzo IP del PC o usa «Cerca in rete».");
                return;
            }
            host = h;
            port = p;
            saveEndpoint();
            userDisconnected = false;
            link.connect(host, port);
        });
        TextView disconnect = Ui.outlineButton(this, "Disconnetti", Ui.RED);
        disconnect.setOnClickListener(v -> {
            userDisconnected = true;
            pairingPending = false;
            link.disconnect();
            refreshAll();
        });
        buttons.addView(search, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams b2 = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b2.setMargins(dp(6), 0, 0, 0);
        buttons.addView(connect, b2);
        LinearLayout.LayoutParams b3 = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b3.setMargins(dp(6), 0, 0, 0);
        buttons.addView(disconnect, b3);
        box.addView(buttons, blp);

        connFoundBox = Ui.column(this);
        LinearLayout.LayoutParams cfb = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cfb.setMargins(0, dp(10), 0, 0);
        box.addView(connFoundBox, cfb);
        fillFoundBox();

        box.addView(Ui.text(this, "1) Avvia TeraD5100-Ricevitore.exe sul PC (Windows).\n2) Telefono e PC sulla stessa rete: Wi-Fi, hotspot del telefono oppure tethering USB.\n3) Tocca «Cerca in rete»: il ricevitore risponde con nome del PC e porta. In alternativa digita IP e porta.\nPorta predefinita: 51700 (ricerca UDP 51701).", 11.5f, Ui.MUTED, false));

        AlertDialog.Builder b = dialogBuilder()
                .setTitle("Ricevitore USB virtuale")
                .setView(box)
                .setNegativeButton("Chiudi", null);
        connDialog = b.create();
        connDialog.setOnShowListener(d -> refreshConnDialog());
        connDialog.show();
        refreshConnDialog();
    }

    private void styleEdit(EditText e) {
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.DIM);
        e.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(10)));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
    }

    private int parsePort(String s) {
        try {
            int p = Integer.parseInt(s.trim());
            if (p > 0 && p < 65536) return p;
        } catch (Exception ignored) {
        }
        return LinkClient.DEFAULT_PORT;
    }

    private void refreshConnDialog() {
        if (connDialogStatus == null) return;
        if (linkConnected) {
            boolean usbCom = "usb-com".equals(engine.settings.iface);
            connDialogStatus.setText("● Collegato a " + (receiverName.isEmpty() ? connectedHost : receiverName) + " (" + connectedHost + ":" + connectedPort + ") · "
                    + (usbCom ? "USB-COM: dati sul COM virtuale" : (receiverHid ? "tastiera HID attiva" : "solo display")));
            connDialogStatus.setTextColor(Ui.GREEN);
        } else if (linkConnecting) {
            connDialogStatus.setText("● Connessione a " + host + ":" + port + "…");
            connDialogStatus.setTextColor(Ui.AMBER);
        } else if (discovering) {
            connDialogStatus.setText("● Ricerca del ricevitore sulla rete locale…");
            connDialogStatus.setTextColor(Ui.AMBER);
        } else {
            connDialogStatus.setText("○ Non collegato" + (linkError.isEmpty() ? "" : " — " + linkError));
            connDialogStatus.setTextColor(Ui.MUTED);
        }
    }

    private void fillFoundBox() {
        if (connFoundBox == null) return;
        connFoundBox.removeAllViews();
        if (lastFound == null || lastFound.isEmpty()) return;
        connFoundBox.addView(Ui.text(this, "Ricevitori trovati (tocca per collegare):", 12f, Ui.MUTED, true));
        for (final LinkClient.Found f : lastFound) {
            TextView row = Ui.text(this, "● " + f.label(), 13f, Ui.GREEN, true);
            row.setPadding(dp(10), dp(9), dp(10), dp(9));
            row.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(10)));
            LinearLayout.LayoutParams lp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(6), 0, 0);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                host = f.host;
                port = f.port;
                saveEndpoint();
                if (connHostEdit != null) {
                    connHostEdit.setText(host);
                    connPortEdit.setText(String.valueOf(port));
                }
                userDisconnected = false;
                link.connect(host, port);
            });
            connFoundBox.addView(row, lp);
        }
    }

    private void showSettingsDialog() {
        Settings s = engine.settings;
        LinearLayout box = Ui.column(this);
        box.setPadding(dp(20), dp(6), dp(20), dp(10));

        addSettingsSection(box, "Generali");
        addSettingsRow(box, "Modalità", Settings.describeValue("mode", s.mode));
        addSettingsRow(box, "Interfaccia", Settings.describeValue("iface", s.iface));
        addSettingsRow(box, "Layout tastiera", s.layout + " · " + Settings.describeValue("layout", s.layout));
        addSettingsRow(box, "Set di escape", String.valueOf(s.escapeSet) + " · " + EscapeChart.SET_NAMES[s.escapeSet]);
        addSettingsRow(box, "Firmware", "Tera D5100 " + TeraEngine.FW_VERSION);
        addSettingsRow(box, "Batteria", engine.battery + "% (tieni premuto il badge in alto per ricaricarla)");
        addSettingsRow(box, "Accoppiamento", pairingPending ? "in corso…" : (linkConnected ? "accoppiato · LED blu fisso" : "non accoppiato"));

        addSettingsSection(box, "Uscita verso il PC");
        addSettingsRow(box, "Terminatore", Settings.terminatorLabel(s.terminator) + "  →  " + TeraEngine.escapeVisible(engine.terminatorWire()));
        addSettingsRow(box, "Prefisso", s.prefix.isEmpty() ? "—" : "\"" + TeraEngine.escapeVisible(s.prefix) + "\" (" + s.prefix.length() + " car.)");
        addSettingsRow(box, "Suffisso", s.suffix.isEmpty() ? "—" : "\"" + TeraEngine.escapeVisible(s.suffix) + "\" (" + s.suffix.length() + " car.)");
        addSettingsRow(box, "Nascondi primi / ultimi", s.hideFirst + " / " + s.hideLast);
        addSettingsRow(box, "Conversione tastiera", Settings.conversionLabel(s.conversion));
        addSettingsRow(box, "Codice ID", s.codeId ? "On" : "Off");
        addSettingsRow(box, "Sostituzione GS", s.gs ? "On" : "Off");
        addSettingsRow(box, "Timestamp", Settings.timestampLabel(s.timestamp));

        addSettingsSection(box, "Lettura");
        addSettingsRow(box, "Modalità di scansione", Settings.describeValue("trigger", s.trigger));
        addSettingsRow(box, "Sensibilità (sensore)", Settings.sensitivityLabel(s.sensitivity));
        addSettingsRow(box, "Intervallo di lettura", s.readInterval + " ms");
        addSettingsRow(box, "Video all'indietro", Settings.describeValue("video", s.video));
        addSettingsRow(box, "Specchio QR / Data Matrix / Tutte", (s.mirrorQr ? "On" : "Off") + " / " + (s.mirrorDm ? "On" : "Off") + " / " + (s.mirrorAll ? "On" : "Off"));
        addSettingsRow(box, "Aimer / Luci", (s.aimer ? "On" : "Off") + " / " + (s.lights ? "On" : "Off"));

        addSettingsSection(box, "Cicalino e risparmio");
        addSettingsRow(box, "Volume del cicalino", Settings.buzzerLabel(s.buzzer));
        addSettingsRow(box, "Vibrazione", s.vibration ? "On" : "Off");
        addSettingsRow(box, "Timer sonno", Settings.sleepLabel(s.sleep));

        int onCount = 0;
        for (String k : Settings.SYM_KEYS) if (s.sym(k)) onCount++;
        addSettingsSection(box, "Simbologie (" + onCount + " / " + Settings.SYM_KEYS.length + " attive)");
        for (int i = 0; i < Settings.SYM_KEYS.length; i++) {
            boolean on = s.sym(Settings.SYM_KEYS[i]);
            addSettingsRow(box, Settings.SYM_LABELS[i], on ? "On" : "Off", on ? Ui.GREEN : Ui.DIM);
        }

        addSettingsSection(box, "Opzioni simbologia");
        for (int i = 0; i < Settings.OPT_KEYS.length; i++) {
            addSettingsRow(box, Settings.OPT_LABELS[i], Settings.optValueLabel(Settings.OPT_KEYS[i], s.optStr(Settings.OPT_KEYS[i], "")));
        }

        addSettingsSection(box, "Note");
        TextView note = Ui.text(this, "Le impostazioni cambiano solo scansionando i codici di configurazione del manuale Tera D5100 (es. %%SpecCode11 = modalità memorizzazione) con il grilletto o con «Simula lettura». «Predefinito di fabbrica» = %%SpecCode93 ripristina i valori con asterisco del manuale.\n\nOgni codice del manuale è riconosciuto (217 codici di configurazione + codici carattere %%01..%%7F dell'Appendice).", 12f, Ui.MUTED, false);
        box.addView(note, wrapWithTop(dp(6)));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Impostazioni emulate Tera D5100")
                .setView(sv)
                .setPositiveButton("Chiudi", null)
                .show();
    }

    private void addSettingsSection(LinearLayout box, String title) {
        TextView t = Ui.text(this, title.toUpperCase(Locale.ITALIAN), 11.5f, Ui.ORANGE, true);
        t.setPadding(0, dp(12), 0, dp(4));
        box.addView(t);
    }

    private void addSettingsRow(LinearLayout box, String label, String value) {
        addSettingsRow(box, label, value, Ui.TEXT);
    }

    private void addSettingsRow(LinearLayout box, String label, String value, int valueColor) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, dp(4), 0, dp(4));
        TextView l = Ui.text(this, label, 12.5f, Ui.MUTED, false);
        row.addView(l, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = Ui.text(this, value, 12.5f, valueColor, true);
        v.setGravity(Gravity.END);
        v.setPadding(dp(8), 0, 0, 0);
        row.addView(v);
        box.addView(row);
    }

    /**
     * Dettaglio di un codice in MEMORIA: mostra il codice decodificato e, se presente, l'interpretazione
     * GS1/UDI (prodotto/GTIN, lotto, scadenza, data di produzione, seriale, quantità, paese di origine...).
     */
    private void showMemoryRecordDialog(int index) {
        if (index < 0 || index >= engine.memory.size()) return;
        TeraEngine.Record rec = engine.memory.get(index);
        int displayNo = engine.memory.size() - index; // 1 = ultimo codice letto (in cima)
        Gs1Parser.Result parsed = Gs1Parser.parse(rec.raw == null ? "" : rec.raw);

        LinearLayout box = Ui.column(this);
        box.setPadding(dp(20), dp(4), dp(20), dp(6));

        addSettingsSection(box, "Codice decodificato");
        TextView rawTv = Ui.mono(this, rec.raw == null || rec.raw.isEmpty() ? "-" : visibleCode(rec.raw), 15f, Ui.TEXT, true);
        rawTv.setTextIsSelectable(true);
        rawTv.setPadding(dp(10), dp(8), dp(10), dp(8));
        rawTv.setBackground(Ui.roundedStroke(Ui.PANEL_3, 0x00000000, dp(1), dp(9)));
        box.addView(rawTv, wrapWithTop(dp(4)));

        // Lotto e date sempre modificabili (facoltativi) per completare i codici che non li contengono.
        addSettingsSection(box, "Lotto e date");
        addDetailRow(box, "Codice", parsed.gtin);
        final String parsedLot = parsed.lot == null ? "" : parsed.lot.trim();
        String parsedExpiryTmp = dateDisplayToIso(parsed.expiryDate);
        final String parsedExpiryIso = parsedExpiryTmp == null ? "" : parsedExpiryTmp;
        String parsedProdTmp = dateDisplayToIso(parsed.productionDate);
        final String parsedProductionIso = parsedProdTmp == null ? "" : parsedProdTmp;
        String initialLot = rec.lotCode != null && !rec.lotCode.trim().isEmpty() ? rec.lotCode.trim() : parsedLot;
        String initialExpiryIso = rec.expiryDate != null && !rec.expiryDate.trim().isEmpty() ? rec.expiryDate.trim() : parsedExpiryIso;
        String initialProductionIso = rec.productionDate != null && !rec.productionDate.trim().isEmpty() ? rec.productionDate.trim() : parsedProductionIso;

        final EditText lotEdit = new EditText(this);
        lotEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        lotEdit.setSingleLine(true);
        lotEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        lotEdit.setHint("Lotto");
        lotEdit.setText(initialLot);
        lotEdit.setTextColor(Ui.TEXT);
        lotEdit.setHintTextColor(Ui.DIM);
        lotEdit.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(9)));
        lotEdit.setPadding(dp(10), dp(7), dp(10), dp(6));
        lotEdit.setTextSize(15f);
        lotEdit.setContentDescription("Lotto");
        LinearLayout lotRow = Ui.row(this);
        lotRow.setPadding(0, dp(8), 0, dp(2));
        lotRow.addView(Ui.text(this, "Lotto", 13f, Ui.MUTED, false), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        lotRow.addView(lotEdit, Ui.lp(dp(170), LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(lotRow);

        final EditText prodEdit = new EditText(this);
        prodEdit.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
        prodEdit.setSingleLine(true);
        prodEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        prodEdit.setHint("GG/MM/AAAA");
        prodEdit.setText(dateIsoToDisplay(initialProductionIso));
        prodEdit.setTextColor(Ui.TEXT);
        prodEdit.setHintTextColor(Ui.DIM);
        prodEdit.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(9)));
        prodEdit.setPadding(dp(10), dp(6), dp(10), dp(6));
        prodEdit.setGravity(Gravity.END);
        prodEdit.setTextSize(15f);
        prodEdit.setContentDescription("Data di produzione");
        LinearLayout prodRow = Ui.row(this);
        prodRow.setPadding(0, dp(5), 0, dp(2));
        prodRow.addView(Ui.text(this, "Data di produzione", 13f, Ui.MUTED, false), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        prodRow.addView(prodEdit, Ui.lp(dp(150), LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(prodRow);

        final EditText expiryEdit = new EditText(this);
        expiryEdit.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
        expiryEdit.setSingleLine(true);
        expiryEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        expiryEdit.setHint("GG/MM/AAAA");
        expiryEdit.setText(dateIsoToDisplay(initialExpiryIso));
        expiryEdit.setTextColor(Ui.TEXT);
        expiryEdit.setHintTextColor(Ui.DIM);
        expiryEdit.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(9)));
        expiryEdit.setPadding(dp(10), dp(6), dp(10), dp(6));
        expiryEdit.setGravity(Gravity.END);
        expiryEdit.setTextSize(15f);
        expiryEdit.setContentDescription("Data di scadenza");
        LinearLayout expRow = Ui.row(this);
        expRow.setPadding(0, dp(5), 0, dp(2));
        expRow.addView(Ui.text(this, "Data di scadenza", 13f, Ui.MUTED, false), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        expRow.addView(expiryEdit, Ui.lp(dp(150), LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(expRow);

        TextView lotHint = Ui.text(this, "Facoltativi · inviati a Magazzino (lotto esistente: dati in archivio).", 11f, Ui.DIM, false);
        box.addView(lotHint, wrapWithTop(dp(4)));

        // Quantità articoli: AI 37 per codici GS1, valore libero (1..999) per i codici senza AI 37.
        final boolean isGs1Qty = parsed.gs1 && !parsed.fields.isEmpty();
        final EditText qtyEdit = new EditText(this);
        qtyEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        qtyEdit.setSingleLine(true);
        qtyEdit.setText(String.valueOf(TeraEngine.effectiveQuantity(rec)));
        qtyEdit.setTextColor(Ui.TEXT);
        qtyEdit.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(9)));
        qtyEdit.setPadding(dp(10), dp(7), dp(10), dp(7));
        qtyEdit.setGravity(Gravity.END);
        qtyEdit.setTextSize(15f);
        qtyEdit.setContentDescription("Quantità");
        LinearLayout qrow = Ui.row(this);
        qrow.setGravity(Gravity.CENTER_VERTICAL);
        qrow.setPadding(0, dp(10), 0, dp(2));
        qrow.addView(Ui.text(this, "Quantità", 13f, Ui.MUTED, false), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        qrow.addView(qtyEdit, Ui.lp(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(qrow);
        TextView qhint = Ui.text(this, isGs1Qty
                ? "AI 37 · default 1"
                : "1-999 · inviato al PC ripetuto",
                11f, Ui.DIM, false);
        box.addView(qhint);

        // Descrizione articolo: testo libero salvato nel record di MEMORIA.
        addSettingsSection(box, "Descrizione articolo");
        final EditText descEdit = new EditText(this);
        descEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        descEdit.setSingleLine(true);
        descEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
        descEdit.setHint("Descrizione articolo");
        descEdit.setText(engine.recordDescription(rec));
        descEdit.setTextColor(Ui.TEXT);
        descEdit.setHintTextColor(Ui.DIM);
        descEdit.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(9)));
        descEdit.setPadding(dp(10), dp(8), dp(10), dp(8));
        descEdit.setTextSize(15f);
        descEdit.setContentDescription("Descrizione articolo");
        box.addView(descEdit, wrapWithTop(dp(4)));
        TextView descHint = Ui.text(this, "Max 200 caratteri.", 11f, Ui.DIM, false);
        box.addView(descHint, wrapWithTop(dp(4)));

        // Foto prodotto: Scatta foto apre la fotocamera; dopo lo scatto mostra l'anteprima con X per rimuoverla.
        addSettingsSection(box, "Foto prodotto");
        final PhotoSection photoSection = new PhotoSection();
        photoSection.rawCode = rec.raw == null ? "" : rec.raw;

        final TextView photoBtn = Ui.button(this, "Scatta foto", Ui.ORANGE, 0xFFFFFFFF);
        photoBtn.setContentDescription("Scatta una foto del prodotto e inviala al magazzino");
        photoBtn.setOnClickListener(v -> startProductPhotoCapture(rec, photoSection, descEdit.getText().toString()));
        photoSection.takeBtn = photoBtn;

        final FrameLayout photoBox = new FrameLayout(this);
        final ImageView photoPreview = new ImageView(this);
        photoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photoPreview.setBackground(Ui.roundedStroke(Ui.PANEL_3, Ui.STROKE, dp(1), dp(10)));
        photoPreview.setClipToOutline(true);
        photoPreview.setContentDescription("Anteprima foto prodotto");
        photoBox.addView(photoPreview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(190)));
        final TextView removePhoto = Ui.text(this, "✕", 20f, 0xFFFFFFFF, true);
        removePhoto.setGravity(Gravity.CENTER);
        removePhoto.setBackground(Ui.rounded(0xCCB91C1C, dp(18)));
        removePhoto.setClickable(true);
        removePhoto.setFocusable(true);
        removePhoto.setContentDescription("Rimuovi foto prodotto");
        FrameLayout.LayoutParams xlp = new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP | Gravity.END);
        xlp.setMargins(0, dp(8), dp(8), 0);
        photoBox.addView(removePhoto, xlp);
        removePhoto.setOnClickListener(v -> removeProductPhoto(photoSection));
        photoSection.previewBox = photoBox;
        photoSection.preview = photoPreview;
        photoSection.removeBtn = removePhoto;

        final TextView photoStatus = Ui.text(this, "Inviata a Magazzino; offline in Pictures/TeraD5100. X per rimuovere.", 11f, Ui.DIM, false);
        photoSection.status = photoStatus;

        box.addView(photoBtn, wrapWithTop(dp(4)));
        box.addView(photoBox, wrapWithTop(dp(4)));
        box.addView(photoStatus, wrapWithTop(dp(6)));
        applyPhotoSectionState(photoSection);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(String.format(Locale.ITALY, "Dettaglio codice · MEMORIA %02d", displayNo))
                .setView(sv)
                .setNegativeButton("Chiudi", null);
        builder.setPositiveButton("Salva", null);
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(di -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String expText = expiryEdit.getText().toString().trim();
                String newExpiryIso = "";
                if (!expText.isEmpty()) {
                    String parsedDate = dateDisplayToIso(expText);
                    if (parsedDate == null) {
                        expiryEdit.setError("Data non valida");
                        expiryEdit.requestFocus();
                        return;
                    }
                    newExpiryIso = parsedDate;
                }
                String prodText = prodEdit.getText().toString().trim();
                String newProductionIso = "";
                if (!prodText.isEmpty()) {
                    String parsedDate = dateDisplayToIso(prodText);
                    if (parsedDate == null) {
                        prodEdit.setError("Data non valida");
                        prodEdit.requestFocus();
                        return;
                    }
                    newProductionIso = parsedDate;
                }
                boolean changed = false;
                int q = 1;
                try {
                    q = Integer.parseInt(qtyEdit.getText().toString().trim());
                } catch (Exception ignored) {
                }
                if (q < 1) q = 1;
                if (isGs1Qty) {
                    if (q > 999999) q = 999999;
                    final String oldRaw = rec.raw == null ? "" : rec.raw;
                    final int oldQty = rec.quantity;
                    String updated = Gs1Parser.setQuantity(oldRaw, q);
                    if (updated == null) updated = oldRaw;
                    rec.raw = updated;
                    rec.quantity = q;
                    if (!oldRaw.equals(updated) || oldQty != rec.quantity) changed = true;
                } else {
                    if (q > 999) q = 999;
                    if (rec.quantity != q) {
                        rec.quantity = q;
                        changed = true;
                    }
                }
                String newDesc = descEdit.getText().toString().trim();
                if (newDesc.length() > 200) newDesc = newDesc.substring(0, 200);
                String oldDesc = engine.recordDescription(rec);
                if (!newDesc.equals(oldDesc)) {
                    engine.setDescription(rec, newDesc);
                    changed = true;
                }
                // Lotto/scadenza manuali: se coincidono con quelli letti dal codice non servono override.
                String newLot = lotEdit.getText().toString().trim();
                if (newLot.length() > 40) newLot = newLot.substring(0, 40);
                String newLotStored = newLot.equals(parsedLot) ? "" : newLot;
                String newExpiryStored = newExpiryIso.equals(parsedExpiryIso) ? "" : newExpiryIso;
                String newProductionStored = newProductionIso.equals(parsedProductionIso) ? "" : newProductionIso;
                String oldLot = rec.lotCode == null ? "" : rec.lotCode;
                String oldExpiry = rec.expiryDate == null ? "" : rec.expiryDate;
                String oldProduction = rec.productionDate == null ? "" : rec.productionDate;
                if (!newLotStored.equals(oldLot) || !newExpiryStored.equals(oldExpiry) || !newProductionStored.equals(oldProduction)) {
                    rec.lotCode = newLotStored;
                    rec.expiryDate = newExpiryStored;
                    rec.productionDate = newProductionStored;
                    changed = true;
                }
                if (changed) {
                    saveEngine();
                    refreshMemoryCard();
                    feedback.vibrate(15);
                }
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    private void setPhotoButtonBusy(TextView btn, boolean busy, String label) {
        if (btn == null) return;
        btn.setEnabled(!busy);
        btn.setAlpha(busy ? 0.55f : 1f);
        btn.setText(label);
    }

    /** Mostra l'anteprima della foto (con X) se esiste, altrimenti il pulsante Scatta foto. */
    private void applyPhotoSectionState(PhotoSection section) {
        if (section == null) return;
        File f = PhotoStore.internalFile(this, section.rawCode);
        android.graphics.Bitmap bmp = null;
        if (f.exists() && f.length() > 0) {
            try {
                bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
            } catch (Exception ignored) {
            }
        }
        if (bmp != null) {
            section.preview.setImageBitmap(bmp);
            section.previewBox.setVisibility(View.VISIBLE);
            section.removeBtn.setVisibility(View.VISIBLE);
            section.takeBtn.setVisibility(View.GONE);
        } else {
            section.preview.setImageDrawable(null);
            section.previewBox.setVisibility(View.GONE);
            section.removeBtn.setVisibility(View.GONE);
            section.takeBtn.setVisibility(View.VISIBLE);
            section.takeBtn.setText("Scatta foto");
            section.takeBtn.setEnabled(true);
            section.takeBtn.setAlpha(1f);
        }
    }

    /** X sulla foto: cancella la copia interna e quella locale per poter scattare una nuova foto. */
    private void removeProductPhoto(final PhotoSection section) {
        if (section == null || section.removeBtn == null) return;
        section.removeBtn.setEnabled(false);
        new Thread(() -> {
            PhotoStore.deleteInternal(MainActivity.this, section.rawCode);
            try {
                PhotoStore.deleteLocal(MainActivity.this, section.rawCode);
            } catch (Exception ignored) {
            }
            runOnUiThread(() -> {
                if (section.removeBtn != null) section.removeBtn.setEnabled(true);
                applyPhotoSectionState(section);
                if (section.status != null) {
                    section.status.setTextColor(Ui.MUTED);
                    section.status.setText("Foto rimossa: puoi scattare una nuova foto.");
                }
            });
        }, "terad5100-photo-remove").start();
    }

    private void startProductPhotoCapture(final TeraEngine.Record rec, final PhotoSection section, final String description) {
        if (!hasCameraPermission()) {
            requireCameraPermission();
            if (section != null && section.status != null) {
                section.status.setTextColor(Ui.RED);
                section.status.setText("Consenti l'accesso alla fotocamera per scattare la foto.");
            }
            return;
        }
        if (section == null) return;
        pendingPhotoRaw = rec.raw == null ? "" : rec.raw;
        pendingPhotoDescription = description == null ? "" : description.trim();
        pendingPhotoSection = section;
        setPhotoButtonBusy(section.takeBtn, true, "Apertura fotocamera...");
        section.status.setTextColor(Ui.MUTED);
        section.status.setText("Apertura fotocamera...");
        // Rilascia subito la fotocamera del mirino prima di aprire la schermata foto.
        stopPreviewCamera(true);
        Intent i = new Intent(this, ProductPhotoActivity.class);
        i.putExtra(ProductPhotoActivity.EXTRA_CODE, Gs1Parser.parse(pendingPhotoRaw).gtin);
        startActivityForResult(i, REQ_PRODUCT_PHOTO);
    }

    private void uploadProductPhoto(final String rawCode, final String dataUrl, final boolean overwrite, final PhotoSection section, final String description) {
        new Thread(() -> {
            String hint = !connectedHost.isEmpty() ? connectedHost : host;
            final String desc = description == null ? "" : description;
            final PhotoSender.Result res = PhotoSender.send(hint, rawCode, desc, dataUrl, overwrite);
            if (res.status == PhotoSender.Status.PHOTO_EXISTS) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String who = ((res.itemCode.isEmpty() ? "" : res.itemCode + " - ") + res.itemDescription).trim();
                    String msg = (who.isEmpty() ? "L'articolo" : "Il prodotto " + who)
                            + " ha gia' una foto in magazzino.\n\nVuoi sovrascriverla con questa nuova foto?";
                    new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle("Foto gia' presente")
                            .setMessage(msg)
                            .setPositiveButton("Sovrascrivi", (d, w) -> {
                                if (section.status != null) {
                                    section.status.setTextColor(Ui.MUTED);
                                    section.status.setText("Sovrascrittura foto in corso...");
                                }
                                uploadProductPhoto(rawCode, dataUrl, true, section, description);
                            })
                            .setNegativeButton("Annulla", (d, w) -> finishProductPhoto(section, false,
                                    "Foto non inviata: la foto esistente in magazzino non e' stata modificata."))
                            .show();
                });
                return;
            }
            if (res.status == PhotoSender.Status.UNAVAILABLE) {
                // Offline o PC non disponibile: la foto non va persa, si salva sul telefono.
                runOnUiThread(() -> {
                    if (section.status != null) section.status.setText("Magazzino non disponibile: salvataggio foto in locale...");
                    saveProductPhotoLocally(rawCode, dataUrl, section, "Offline: ");
                });
                return;
            }
            runOnUiThread(() -> {
                if (res.status == PhotoSender.Status.OK) {
                    String msg = res.draft
                            ? "Nome e foto pronti in Nuovo articolo sul PC"
                            : (res.overwritten ? "Foto sostituita nel magazzino" : "Foto inviata al magazzino");
                    if (!res.itemCode.isEmpty()) {
                        msg += " per " + res.itemCode + (res.itemDescription.isEmpty() ? "" : " - " + res.itemDescription);
                    }
                    if (!res.fileName.isEmpty()) msg += " (" + res.fileName + ")";
                    finishProductPhoto(section, true, msg + ".");
                    feedback.vibrate(18);
                    try {
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                    } catch (Exception ignored) {
                    }
                } else {
                    String err = res.message == null || res.message.trim().isEmpty() ? "invio non riuscito" : res.message.trim();
                    finishProductPhoto(section, false, "Foto non inviata: " + err);
                }
            });
        }, "terad5100-photo-upload").start();
    }

    private void saveProductPhotoLocally(final String rawCode, final String dataUrl, final PhotoSection section, final String prefix) {
        new Thread(() -> {
            try {
                final String path = PhotoStore.saveLocal(MainActivity.this, rawCode, dataUrl);
                runOnUiThread(() -> {
                    String msg = prefix + "foto salvata in locale: " + path;
                    finishProductPhoto(section, true, msg + ".");
                    feedback.vibrate(18);
                    try {
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                    } catch (Exception ignored) {
                    }
                });
            } catch (Exception e) {
                final String err = e.getMessage() == null ? "errore sconosciuto" : e.getMessage();
                runOnUiThread(() -> finishProductPhoto(section, false, "Salvataggio locale non riuscito: " + err));
            }
        }, "terad5100-photo-local").start();
    }

    private void finishProductPhoto(PhotoSection section, boolean success, String message) {
        if (section == null) return;
        applyPhotoSectionState(section);
        if (section.removeBtn != null) section.removeBtn.setEnabled(true);
        if (section.status != null) {
            section.status.setTextColor(success ? Ui.GREEN : Ui.RED);
            section.status.setText(message);
        }
    }

    /* ==================== invio foto dopo "Invia al PC" / "Carica tutti i codici" ==================== */

    private static final class BatchConflict {
        final PhotoSender.LocalPhoto photo;
        final PhotoSender.Result firstResult;

        BatchConflict(PhotoSender.LocalPhoto photo, PhotoSender.Result firstResult) {
            this.photo = photo;
            this.firstResult = firstResult;
        }
    }

    private static final class BatchProgress {
        final int total;
        int sent;
        int overwritten;
        int alreadyPresent;
        int notSent;
        final List<String> details = new ArrayList<String>();
        String note = "";

        BatchProgress(int total) {
            this.total = total;
        }
    }

    /** Dopo il buon esito di "Invia al PC" invia a CRI Magazzino le foto dei codici in MEMORIA. */
    private void startBatchPhotoSync(final int codesSent) {
        final List<PhotoSender.LocalPhoto> photos = PhotoSender.collectMemoryPhotos(
                this, new ArrayList<TeraEngine.Record>(engine.memory));
        if (photos.isEmpty()) return;
        new Thread(() -> {
            String hint = !connectedHost.isEmpty() ? connectedHost : host;
            final MagazzinoClient.Server srv = PhotoSender.findServer(hint);
            final BatchProgress progress = new BatchProgress(photos.size());
            if (srv == null) {
                progress.notSent = photos.size();
                progress.note = "Magazzino non raggiungibile: le foto restano sul telefono.";
                runOnUiThread(() -> showBatchSummary(codesSent, progress));
                return;
            }
            final List<BatchConflict> conflicts = new ArrayList<BatchConflict>();
            boolean stop = false;
            for (PhotoSender.LocalPhoto ph : photos) {
                if (stop) {
                    progress.notSent++;
                    continue;
                }
                PhotoSender.Result r = PhotoSender.sendToServer(srv, ph.rawCode, ph.description, ph.dataUrl, false);
                if (r.status == PhotoSender.Status.OK) {
                    progress.sent++;
                } else if (r.status == PhotoSender.Status.PHOTO_EXISTS) {
                    conflicts.add(new BatchConflict(ph, r));
                } else if (r.status == PhotoSender.Status.ITEM_NOT_FOUND) {
                    progress.notSent++;
                    progress.details.add(ph.fileName + ": articolo non trovato in Magazzino");
                } else if (r.status == PhotoSender.Status.UNAVAILABLE) {
                    progress.notSent++;
                    progress.note = r.message;
                    stop = true;
                } else {
                    progress.notSent++;
                    progress.details.add(ph.fileName + ": " + r.message);
                }
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!conflicts.isEmpty()) {
                    showBatchConflictsDialog(codesSent, progress, conflicts, srv);
                } else {
                    showBatchSummary(codesSent, progress);
                }
            });
        }, "terad5100-photo-batch").start();
    }

    /** Una sola conferma per tutte le foto gia' presenti in Magazzino. */
    private void showBatchConflictsDialog(final int codesSent, final BatchProgress progress,
                                          final List<BatchConflict> conflicts, final MagazzinoClient.Server srv) {
        StringBuilder sb = new StringBuilder();
        sb.append(conflicts.size() == 1
                ? "1 articolo ha gia' una foto in magazzino:"
                : conflicts.size() + " articoli hanno gia' una foto in magazzino:");
        int shown = Math.min(8, conflicts.size());
        for (int i = 0; i < shown; i++) {
            BatchConflict c = conflicts.get(i);
            String label = !c.firstResult.itemCode.isEmpty() ? c.firstResult.itemCode : c.photo.fileName;
            if (!c.firstResult.itemDescription.isEmpty()) label += " - " + c.firstResult.itemDescription;
            sb.append("\n\u2022 ").append(label);
        }
        if (conflicts.size() > shown) sb.append("\n\u2022 e altri ").append(conflicts.size() - shown);
        sb.append("\n\nVuoi sovrascriverle tutte con le nuove foto?");
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Foto gia' presenti")
                .setMessage(sb.toString())
                .setPositiveButton("Sovrascrivi tutte", (d, w) -> startBatchOverwrite(codesSent, progress, conflicts, srv))
                .setNegativeButton("Mantieni esistenti", (d, w) -> {
                    progress.alreadyPresent += conflicts.size();
                    showBatchSummary(codesSent, progress);
                })
                .show();
    }

    private void startBatchOverwrite(final int codesSent, final BatchProgress progress,
                                     final List<BatchConflict> conflicts, final MagazzinoClient.Server srv) {
        new Thread(() -> {
            boolean stop = false;
            for (BatchConflict c : conflicts) {
                if (stop) {
                    progress.notSent++;
                    continue;
                }
                PhotoSender.Result r = PhotoSender.sendToServer(srv, c.photo.rawCode, c.photo.description, c.photo.dataUrl, true);
                if (r.status == PhotoSender.Status.OK) {
                    progress.sent++;
                    progress.overwritten++;
                } else if (r.status == PhotoSender.Status.PHOTO_EXISTS) {
                    progress.alreadyPresent++;
                } else if (r.status == PhotoSender.Status.ITEM_NOT_FOUND) {
                    progress.notSent++;
                    progress.details.add(c.photo.fileName + ": articolo non trovato in Magazzino");
                } else if (r.status == PhotoSender.Status.UNAVAILABLE) {
                    progress.notSent++;
                    progress.note = r.message;
                    stop = true;
                } else {
                    progress.notSent++;
                    progress.details.add(c.photo.fileName + ": " + r.message);
                }
            }
            runOnUiThread(() -> showBatchSummary(codesSent, progress));
        }, "terad5100-photo-overwrite").start();
    }

    private void showBatchSummary(int codesSent, BatchProgress p) {
        if (isFinishing() || isDestroyed()) return;
        StringBuilder sb = new StringBuilder();
        sb.append("Codici inviati al PC: ").append(codesSent).append("\n");
        sb.append("Foto inviate: ").append(p.sent);
        if (p.overwritten > 0) sb.append(" (sostituite: ").append(p.overwritten).append(")");
        sb.append("\n");
        sb.append("Foto gia' presenti (non sostituite): ").append(p.alreadyPresent).append("\n");
        sb.append("Foto non inviate: ").append(p.notSent);
        if (p.note != null && !p.note.isEmpty()) sb.append("\n").append(p.note);
        if (!p.details.isEmpty()) {
            sb.append("\n\nDettagli:");
            int max = Math.min(8, p.details.size());
            for (int i = 0; i < max; i++) sb.append("\n\u2022 ").append(p.details.get(i));
            if (p.details.size() > max) sb.append("\n\u2022 e altri ").append(p.details.size() - max);
        }
        if (p.notSent > 0) sb.append("\n\nLe foto non inviate restano sul telefono.");
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Invio al PC completato")
                .setMessage(sb.toString())
                .setPositiveButton("OK", null)
                .show();
        if (p.sent > 0) feedback.vibrate(18);
    }

    /** Converte una data ISO AAAA-MM-GG in GG/MM/AAAA per la casella di testo. */
    private static String dateIsoToDisplay(String iso) {
        if (iso == null || !iso.matches("\\d{4}-\\d{2}-\\d{2}")) return "";
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    /**
     * Converte il testo della casella scadenza (GG/MM/AAAA oppure AAAA-MM-GG) in ISO AAAA-MM-GG.
     * Restituisce "" se vuoto, null se la data non e' valida.
     */
    private static String dateDisplayToIso(String input) {
        String s = input == null ? "" : input.trim();
        if (s.isEmpty()) return "";
        String pattern;
        if (s.matches("\\d{2}/\\d{2}/\\d{4}")) pattern = "dd/MM/yyyy";
        else if (s.matches("\\d{4}-\\d{2}-\\d{2}")) pattern = "yyyy-MM-dd";
        else return null;
        try {
            java.text.SimpleDateFormat in = new java.text.SimpleDateFormat(pattern, Locale.ROOT);
            in.setLenient(false);
            java.util.Date d = in.parse(s);
            java.text.SimpleDateFormat out = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            return out.format(d);
        } catch (Exception e) {
            return null;
        }
    }

    /** Riga etichetta/valore del dettaglio MEMORIA; restituisce 1 se il valore era presente, 0 se no. */
    private int addDetailRow(LinearLayout box, String label, String value) {
        if (value == null || value.trim().isEmpty()) return 0;
        LinearLayout row = Ui.row(this);
        row.setPadding(0, dp(7), 0, dp(7));
        row.addView(Ui.text(this, label, 13f, Ui.MUTED, false), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView val = Ui.text(this, value, 15f, Ui.TEXT, true);
        val.setGravity(Gravity.END);
        val.setPadding(dp(10), 0, 0, 0);
        val.setTextIsSelectable(true);
        row.addView(val);
        box.addView(row);
        return 1;
    }

    private void showHistoryDialog() {
        LinearLayout box = Ui.column(this);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        for (LastRead r : history) {
            LinearLayout row = Ui.column(this);
            row.setPadding(0, dp(7), 0, dp(7));
            row.addView(Ui.text(this, formatTime(r.time, "dd/MM/yyyy HH:mm:ss") + " · " + Ui.statusLabel(r.status), 11f, Ui.statusColor(r.status), true));
            row.addView(Ui.text(this, r.label, 13f, Ui.TEXT, true));
            row.addView(Ui.mono(this, r.raw, 12f, Ui.TEXT, false));
            if (r.wireText != null && !r.wireText.isEmpty() && !r.wireText.startsWith("—")) {
                row.addView(Ui.mono(this, "→ " + r.wireText, 11.5f, Ui.YELLOW, false));
            }
            box.addView(row);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Cronologia letture (" + history.size() + ")")
                .setView(sv)
                .setPositiveButton("Chiudi", null)
                .show();
    }
}
