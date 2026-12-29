package it.terad5100;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.ImageFormat;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import it.terad5100.core.Settings;
import it.terad5100.core.TeraEngine;

/**
 * Sezione "Scanner avanzato" di TeraD5100: schermo intero dedicato, diversa dallo scanner di
 * sistema (il mirino della schermata principale). Usa la stessa fotocamera posteriore ma con
 * risoluzione piu' alta (fino a 1280 px), zoom 1,5x, torcia sempre accesa e il motore
 * SensitiveScanner: zona sensibile centrale ingrandita, normalizzazione del contrasto, soglia
 * adattiva locale, raddrizzamento, estrazione PURE, formati estesi e codici invertiti.
 *
 * Restituisce a MainActivity il codice letto (RESULT_CODE / RESULT_FORMAT) dopo aver mostrato
 * per ~0,65 s l'aggancio verde, cosi' l'elaborazione (comandi, memoria, invio al PC) resta quella
 * unica dell'emulatore.
 */
public class AdvancedScanActivity extends Activity {
    static final String EXTRA_FORMATS = "formats";
    static final String EXTRA_CODE128_DATA = "code128Data";
    static final String EXTRA_ALLOW_INVERTED = "allowInverted";
    static final String RESULT_CODE = "code";
    static final String RESULT_FORMAT = "format";

    private static final String TAG = "TeraD5100";
    private static final long LOCK_SHOW_MS = 650L;
    private static final int REQ_CAMERA_ADV = 77;
    private static final int AMBER = 0xFFF5B841;
    private static final int GREEN = 0xFF35D07F;
    private static final int CYAN = 0xFF57D8E8;

    private FrameLayout previewBox;
    private SurfaceView surfaceView;
    private SurfaceHolder holder;
    private Overlay overlay;
    private TextView statusPill;
    private TextView infoText;
    private TextView torchBadge;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread camThread;
    private Handler camHandler;
    private Camera camera;
    private boolean surfaceReady = false;
    private boolean resumed = false;
    private boolean permissionAsked = false;
    private int previewW = 0;
    private int previewH = 0;
    private int displayOrientation = 0;
    private int zoomValue = 0;
    private int zoomRatio = 100;
    private boolean torchSupported = false;
    private boolean torchOn = false;
    private int[] rotationOrder = {0, 1, -1, 2};

    private List<String> formats = new ArrayList<String>();
    private boolean code128Enabled = true;
    private boolean allowInverted = false;
    private Feedback feedback;
    private SensitiveScanner scanner;

    private volatile boolean scanning = false;
    private volatile boolean lockPending = false;
    private volatile boolean lockShown = false;
    private String lockedCode = "";
    private String lockedFormat = "";
    private long lastDecodeAt = 0;
    private long lastFocusAt = 0;
    private int scanAttempts = 0;
    private long lastUiUpdate = 0;

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        feedback = new Feedback(this);
        Intent in = getIntent();
        if (in != null) {
            String[] arr = in.getStringArrayExtra(EXTRA_FORMATS);
            if (arr != null) {
                for (String f : arr) formats.add(f);
            }
            code128Enabled = in.getBooleanExtra(EXTRA_CODE128_DATA, true);
            allowInverted = in.getBooleanExtra(EXTRA_ALLOW_INVERTED, false);
        }
        if (formats.isEmpty()) formats = TeraEngine.enabledZxingFormats(new Settings());
        buildUi();
        FullScreen.enable(this);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF05090F);

        // ---- barra superiore: chiudi + titolo + torcia ----
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), dp(20), dp(14), dp(10));
        topBar.setBackgroundColor(0xFF0B1322);
        TextView close = Ui.text(this, "✕", 22f, Ui.TEXT, true);
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(10), dp(4), dp(16), dp(4));
        close.setClickable(true);
        close.setFocusable(true);
        close.setContentDescription("Chiudi scanner avanzato");
        close.setOnClickListener(v -> finish());
        topBar.addView(close);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(Ui.text(this, "SCANNER ", 17f, Ui.ORANGE, true));
        titleRow.addView(Ui.text(this, "AVANZATO", 17f, Ui.TEXT, true));
        titles.addView(titleRow);
        titles.addView(Ui.text(this, "multi-strategia · più sensibile", 11f, Ui.MUTED, false));
        topBar.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        torchBadge = Ui.text(this, "🔦", 12f, Ui.MUTED, true);
        torchBadge.setPadding(dp(10), dp(5), dp(10), dp(5));
        torchBadge.setBackground(Ui.rounded(Ui.PANEL_2, dp(9)));
        torchBadge.setContentDescription("Torcia spenta: tocca per accendere");
        torchBadge.setClickable(true);
        torchBadge.setFocusable(true);
        torchBadge.setOnClickListener(v -> toggleTorchFromBadge());
        topBar.addView(torchBadge);
        root.addView(topBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // ---- anteprima fotocamera con overlay ----
        previewBox = new FrameLayout(this);
        previewBox.setBackgroundColor(0xFF05090F);
        surfaceView = new SurfaceView(this);
        previewBox.addView(surfaceView, new FrameLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        previewBox.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int bw = r - l;
            int bh = b - t;
            if (bw <= 0 || bh <= 0) return;
            int sw = Math.min(bw, Math.round(bh * 4f / 3f));
            int sh = Math.round(sw * 0.75f);
            if (sh > bh) {
                sh = bh;
                sw = Math.round(bh * 4f / 3f);
            }
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surfaceView.getLayoutParams();
            if (lp.width != sw || lp.height != sh) {
                lp.width = sw;
                lp.height = sh;
                lp.gravity = Gravity.CENTER;
                surfaceView.setLayoutParams(lp);
            }
        });
        holder = surfaceView.getHolder();
        holder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder h) {
                surfaceReady = true;
                requestOpenCamera();
            }

            @Override
            public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder h) {
                surfaceReady = false;
                releaseCameraAsync();
            }
        });
        overlay = new Overlay(this);
        previewBox.addView(overlay, new FrameLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        root.addView(previewBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- pannello inferiore: stato, risoluzione/strategia, suggerimento ----
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setPadding(dp(16), dp(12), dp(16), dp(24));
        bottom.setBackgroundColor(0xFF0B1322);

        statusPill = Ui.text(this, "● Ricerca multi-strategia…", 12.5f, 0xFF0A1020, true);
        statusPill.setGravity(Gravity.CENTER);
        statusPill.setPadding(dp(14), dp(6), dp(14), dp(6));
        statusPill.setBackground(Ui.rounded(AMBER, dp(20)));
        bottom.addView(statusPill);

        infoText = Ui.text(this, "Apertura fotocamera…", 11.5f, Ui.MUTED, false);
        infoText.setGravity(Gravity.CENTER);
        infoText.setPadding(0, dp(8), 0, 0);
        bottom.addView(infoText);

        TextView hint = Ui.text(this, "Inquadra il codice nella zona sensibile azzurra al centro: ingrandimento, contrasto, soglia adattiva e raddrizzamento sono automatici. Tocca ✕ per annullare.", 11.5f, Ui.MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(4), 0, 0);
        bottom.addView(hint);
        root.addView(bottom, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        FullScreen.enable(this);
        resumed = true;
        scanning = true;
        resetUiForScan();
        if (!hasCameraPermission()) {
            if (!permissionAsked) {
                permissionAsked = true;
                requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_ADV);
            } else {
                statusPill.setText("Permesso fotocamera necessario");
            }
            return;
        }
        ui.postDelayed(() -> FullScreen.enable(this), 150);
        ui.postDelayed(() -> FullScreen.enable(this), 700);
        if (surfaceReady) requestOpenCamera();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) FullScreen.enable(this);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_CAMERA_ADV) return;
        if (hasCameraPermission() && resumed && surfaceReady) requestOpenCamera();
        else if (!hasCameraPermission() && statusPill != null) statusPill.setText("Permesso fotocamera negato");
    }

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onPause() {
        scanning = false;
        lockPending = false;
        lockShown = false;
        ui.removeCallbacksAndMessages(null);
        resumed = false;
        releaseCameraAsync();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        releaseCameraAsync();
        if (camHandler != null) camHandler.post(() -> {
            if (camThread != null) camThread.quitSafely();
        });
        camThread = null;
        camHandler = null;
        if (feedback != null) feedback.release();
        super.onDestroy();
    }

    private void resetUiForScan() {
        if (statusPill != null) {
            statusPill.setText("● Ricerca multi-strategia…");
            statusPill.setTextColor(0xFF0A1020);
            statusPill.setBackground(Ui.rounded(AMBER, dp(20)));
        }
        if (overlay != null) overlay.invalidate();
    }

    /* ==================== fotocamera ==================== */

    private void ensureCamThread() {
        if (camThread == null || camHandler == null) {
            camThread = new HandlerThread("AdvScannerCamera");
            camThread.start();
            camHandler = new Handler(camThread.getLooper());
        }
    }

    private void requestOpenCamera() {
        if (!resumed || !surfaceReady || !hasCameraPermission()) return;
        ensureCamThread();
        Handler h = camHandler;
        if (h != null) h.post(this::openCameraOnThread);
    }

    private void releaseCameraAsync() {
        Handler h = camHandler;
        if (h != null) h.post(this::releaseCameraOnThread);
    }

    private void releaseCameraOnThread() {
        Camera c = camera;
        camera = null;
        torchOn = false;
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

    private int findBackCameraId() {
        int n = Camera.getNumberOfCameras();
        Camera.CameraInfo info = new Camera.CameraInfo();
        for (int i = 0; i < n; i++) {
            Camera.getCameraInfo(i, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) return i;
        }
        return n > 0 ? 0 : -1;
    }

    /** Risoluzione piu' alta possibile fino a 1280 px, privilegiando il 4:3. */
    private static Camera.Size choosePreviewSize(List<Camera.Size> sizes) {
        Camera.Size best43 = null;
        Camera.Size bestAny = null;
        for (Camera.Size s : sizes) {
            int max = Math.max(s.width, s.height);
            if (max > 1280) continue;
            long area = (long) s.width * s.height;
            float ratio = (float) max / Math.min(s.width, s.height);
            if (bestAny == null || area > (long) bestAny.width * bestAny.height) bestAny = s;
            if (Math.abs(ratio - 4f / 3f) < 0.08f && (best43 == null || area > (long) best43.width * best43.height)) best43 = s;
        }
        return best43 != null ? best43 : bestAny;
    }

    private int displayOrientationFor(int camId) {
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

    private static int rotationDirFromDisplay(int disp) {
        switch (disp) {
            case 90: return 1;
            case 270: return -1;
            case 180: return 2;
            default: return 0;
        }
    }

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

    private void openCameraOnThread() {
        if (camera != null || !surfaceReady || !resumed) return;
        try {
            int id = findBackCameraId();
            if (id < 0) throw new IOException("Nessuna fotocamera disponibile");
            Camera c = Camera.open(id);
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
            // Zoom 1,5x (indice con rapporto piu' vicino a 150/100)
            zoomValue = 0;
            zoomRatio = 100;
            int maxZoom = 0;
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
                        zoomValue = Math.min(50, maxZoom);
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
            c.setParameters(p);
            displayOrientation = displayOrientationFor(id);
            buildRotationOrder(rotationDirFromDisplay(displayOrientation));
            c.setDisplayOrientation(displayOrientation);
            c.setPreviewDisplay(holder);
            camera = c;
            if (previewW > 0 && previewH > 0) {
                int bufSize = previewW * previewH * ImageFormat.getBitsPerPixel(ImageFormat.NV21) / 8;
                c.addCallbackBuffer(new byte[bufSize]);
                c.setPreviewCallbackWithBuffer(previewCallback);
            }
            c.startPreview();
            // torcia comandata manualmente dal pulsante in alto a destra
            final String msg = previewW + "×" + previewH + " · zoom " + String.format(Locale.ITALY, "%.1f", zoomRatio / 100f)
                    + "× · focus " + chosenFocus + " · torcia " + (torchOn ? "accesa" : "non disponibile");
            Log.d(TAG, "Scanner avanzato: " + msg);
            runOnUiThread(() -> {
                if (infoText != null) infoText.setText(msg);
                updateTorchBadge();
                FullScreen.enable(AdvancedScanActivity.this);
            });
        } catch (Exception e) {
            final String msg = e.getMessage() == null ? "errore sconosciuto" : e.getMessage();
            Log.w(TAG, "Scanner avanzato: fotocamera non disponibile: " + msg);
            runOnUiThread(() -> {
                if (statusPill != null) statusPill.setText("Fotocamera non disponibile (" + msg + ")");
            });
            releaseCameraOnThread();
        }
    }

    private void updateTorchBadge() {
        if (torchBadge == null) return;
        torchBadge.setContentDescription(torchSupported
                ? (torchOn ? "Torcia accesa: tocca per spegnere" : "Torcia spenta: tocca per accendere")
                : "Torcia non disponibile");
        if (torchOn) {
            torchBadge.setText("🔦 ON");
            torchBadge.setTextColor(0xFF0A1020);
            torchBadge.setBackground(Ui.rounded(AMBER, dp(9)));
        } else {
            torchBadge.setText(torchSupported ? "🔦 OFF" : "🔦 —");
            torchBadge.setTextColor(Ui.MUTED);
            torchBadge.setBackground(Ui.rounded(Ui.PANEL_2, dp(9)));
        }
    }

    private void toggleTorchFromBadge() {
        if (!torchSupported) return;
        Handler h = camHandler;
        if (h == null) return;
        h.post(() -> setTorchOnThread(!torchOn));
        if (feedback != null) feedback.vibrate(10);
    }

    private void setTorchOnThread(boolean on) {
        Camera c = camera;
        if (c == null) return;
        if (on && !torchSupported) return;
        if (torchOn == on) return;
        try {
            Camera.Parameters p = c.getParameters();
            p.setFlashMode(on ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
            c.setParameters(p);
            torchOn = on;
            runOnUiThread(this::updateTorchBadge);
        } catch (Exception e) {
            Log.w(TAG, "Scanner avanzato: torcia non disponibile: " + e.getMessage());
        }
    }

    private void triggerAutoFocus() {
        Camera c = camera;
        if (c == null) return;
        try {
            c.cancelAutoFocus();
        } catch (Exception ignored) {
        }
        try {
            c.autoFocus((success, cam) -> {
            });
        } catch (Exception ignored) {
        }
    }

    /* ==================== decodifica ==================== */

    private final Camera.PreviewCallback previewCallback = new Camera.PreviewCallback() {
        @Override
        public void onPreviewFrame(byte[] data, Camera cam) {
            if (data == null) return;
            try {
                if (scanning && !lockPending && !lockShown && cam != null && previewW > 0 && previewH > 0) {
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastFocusAt >= 2500L) {
                        lastFocusAt = now;
                        Handler h = camHandler;
                        if (h != null) h.post(() -> triggerAutoFocus());
                    }
                    if (now - lastDecodeAt >= 50L) {
                        lastDecodeAt = now;
                        SensitiveScanner sc = scanner;
                        if (sc == null) {
                            sc = new SensitiveScanner(formats, allowInverted);
                            scanner = sc;
                        }
                        int dir;
                        if (scanAttempts % 4 == 3) {
                            dir = rotationOrder[1 + ((scanAttempts / 4) % 3)];
                        } else {
                            dir = rotationOrder[0];
                        }
                        scanAttempts++;
                        long t0 = SystemClock.elapsedRealtime();
                        SensitiveScanner.Hit hit;
                        synchronized (sc) {
                            hit = sc.decode(data, previewW, previewH, dir);
                        }
                        long ms = SystemClock.elapsedRealtime() - t0;
                        String strat = sc.lastStrategy();
                        if (hit != null && hit.text != null && !hit.text.trim().isEmpty()) {
                            String code = hit.text.replaceAll("[\\r\\n]+$", "");
                            String fmt = hit.format == null ? "" : hit.format;
                            boolean code128Disabled = "CODE_128".equals(fmt) && !code128Enabled && !TeraEngine.isProgrammingCode(code);
                            if (!code128Disabled) {
                                lockPending = true;
                                final String fCode = code;
                                final String fFmt = fmt;
                                final String fStrat = hit.strategy;
                                final long fMs = ms;
                                Log.d(TAG, "Scanner avanzato: letto [" + fFmt + "] " + fCode + " in " + fMs + " ms (" + fStrat + ")");
                                runOnUiThread(() -> onCodeLocked(fCode, fFmt, fStrat, fMs));
                            }
                        } else {
                            final String fStrat = strat;
                            final long fMs = ms;
                            if (now - lastUiUpdate > 300L) {
                                lastUiUpdate = now;
                                runOnUiThread(() -> {
                                    if (scanning && !lockShown && statusPill != null) {
                                        statusPill.setText("● Ricerca… " + fStrat + " (" + fMs + " ms)");
                                    }
                                });
                            }
                            if (scanAttempts <= 3 || scanAttempts % 20 == 0) {
                                Log.d(TAG, "Scanner avanzato #" + scanAttempts + " rot=" + dir + " " + previewW + "x" + previewH
                                        + " in " + ms + " ms (" + strat + ")");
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

    private void onCodeLocked(final String code, final String format, final String strategy, final long ms) {
        if (!scanning || lockShown) return;
        lockShown = true;
        lockedCode = code;
        lockedFormat = format;
        String label = formatLabel(format);
        String preview = code.replace('\n', ' ').replace('\r', ' ');
        if (preview.length() > 26) preview = preview.substring(0, 26) + "…";
        statusPill.setText("✓ " + label + " agganciato" + (preview.isEmpty() ? "" : " · " + preview));
        statusPill.setTextColor(0xFF062015);
        statusPill.setBackground(Ui.rounded(GREEN, dp(20)));
        if (infoText != null) infoText.setText(strategy + " · " + ms + " ms");
        if (overlay != null) overlay.invalidate();
        if (feedback != null) feedback.vibrate(25);
        Handler h = camHandler;
        if (h != null) h.post(() -> setTorchOnThread(false));
        ui.postDelayed(() -> {
            if (!lockShown) return;
            Intent out = new Intent();
            out.putExtra(RESULT_CODE, lockedCode);
            out.putExtra(RESULT_FORMAT, lockedFormat);
            setResult(RESULT_OK, out);
            finish();
        }, LOCK_SHOW_MS);
    }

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

    /* ==================== overlay del mirino ==================== */

    /** Mirino dello scanner avanzato: zona sensibile azzurra, linea di scansione, aggancio verde. */
    private final class Overlay extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF roi = new RectF();
        private final Path path = new Path();

        Overlay(android.content.Context c) {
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

            // barre scure fuori dal 4:3
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF05090F);
            if (rect.left > 0) {
                canvas.drawRect(0, 0, rect.left, h, paint);
                canvas.drawRect(rect.right, 0, w, h, paint);
            }
            if (rect.top > 0) {
                canvas.drawRect(rect.left, 0, rect.right, rect.top, paint);
                canvas.drawRect(rect.left, rect.bottom, rect.right, h, paint);
            }

            // angoli arancioni
            float c = dp(22);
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

            // zona sensibile: 72% centrale (stesso ritaglio usato da SensitiveScanner)
            float roiW = rect.width() * 0.72f;
            float roiH = rect.height() * 0.72f;
            float roiL = rect.left + (rect.width() - roiW) / 2f;
            float roiT = rect.top + (rect.height() - roiH) / 2f;
            roi.set(roiL, roiT, roiL + roiW, roiT + roiH);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(7), dp(5)}, 0));
            paint.setColor(CYAN);
            canvas.drawRoundRect(roi, dp(10), dp(10), paint);
            paint.setPathEffect(null);

            if (lockShown) {
                // aggancio: riquadro verde attorno alla zona sensibile
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x332EE59D);
                canvas.drawRoundRect(roi, dp(10), dp(10), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(9));
                paint.setColor(0x552EE59D);
                canvas.drawRoundRect(roi, dp(10), dp(10), paint);
                paint.setStrokeWidth(dp(3.2f));
                paint.setColor(0xFF2EE59D);
                canvas.drawRoundRect(roi, dp(10), dp(10), paint);
                return;
            }

            // etichetta zona sensibile
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(CYAN);
            paint.setTextSize(dp(9.5f));
            paint.setFakeBoldText(true);
            canvas.drawText("ZONA SENSIBILE", roi.left + dp(2), roi.top - dp(7), paint);
            paint.setFakeBoldText(false);

            // linea di scansione animata dentro la zona sensibile
            if (scanning) {
                float phase = (SystemClock.uptimeMillis() % 1800L) / 1800f;
                float y = roi.top + dp(8) + (roi.height() - dp(16)) * (phase < 0.5f ? phase * 2f : (1f - phase) * 2f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2.4f));
                paint.setColor(AMBER);
                canvas.drawLine(roi.left + dp(12), y, roi.right - dp(12), y, paint);
                postInvalidateOnAnimation();
            }
        }
    }
}
