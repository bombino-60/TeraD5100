package it.terad5100;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Schermata fotocamera per la foto prodotto: anteprima a schermo intero, pulsante Scatta e
 * Annulla. Restituisce a MainActivity il JPEG come data URL (EXTRA_DATA_URL).
 */
public class ProductPhotoActivity extends Activity implements SurfaceHolder.Callback {
    static final String EXTRA_DATA_URL = "photoDataUrl";
    static final String EXTRA_CODE = "photoCode";
    private static final int REQ_CAMERA_PHOTO = 91;

    private SurfaceView surfaceView;
    private SurfaceHolder holder;
    private TextView statusView;
    private TextView shutterBtn;
    private TextView torchBtn;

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
    private boolean torchSupported = false;
    private boolean torchOn = false;
    private volatile boolean captureRequested = false;
    private volatile boolean busy = false;

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FullScreen.enable(this);
        String code = "";
        Intent in = getIntent();
        if (in != null) code = in.getStringExtra(EXTRA_CODE) == null ? "" : in.getStringExtra(EXTRA_CODE);
        buildUi(code);
        if (!hasCameraPermission()) {
            permissionAsked = true;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_PHOTO);
        }
    }

    private void buildUi(String code) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF05090F);

        LinearLayout top = Ui.column(this);
        top.setPadding(dp(16), dp(10), dp(16), dp(6));
        top.addView(Ui.text(this, "Foto prodotto", 18f, Ui.TEXT, true));
        String sub = code.isEmpty() ? "Inquadra il prodotto e tocca Scatta" : "Codice " + code + " \u2014 inquadra il prodotto e tocca Scatta";
        top.addView(Ui.text(this, sub, 12f, Ui.MUTED, false));
        root.addView(top, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout previewBox = new FrameLayout(this);
        previewBox.setBackgroundColor(Color.BLACK);
        surfaceView = new SurfaceView(this);
        previewBox.addView(surfaceView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(previewBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = Ui.column(this);
        bottom.setBackgroundColor(0xFF0A1020);
        bottom.setPadding(dp(16), dp(10), dp(16), dp(16));
        statusView = Ui.text(this, "Apertura fotocamera...", 12f, Ui.MUTED, false);
        bottom.addView(statusView);

        LinearLayout row = Ui.row(this);
        row.setPadding(0, dp(10), 0, 0);
        torchBtn = Ui.outlineButton(this, "Torcia", Ui.TEXT);
        torchBtn.setVisibility(View.GONE);
        torchBtn.setOnClickListener(v -> toggleTorch());
        row.addView(torchBtn, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView cancel = Ui.outlineButton(this, "Annulla", Ui.TEXT);
        cancel.setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        LinearLayout.LayoutParams clp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMargins(dp(8), 0, 0, 0);
        row.addView(cancel, clp);

        shutterBtn = Ui.button(this, "Scatta", Ui.ORANGE, 0xFFFFFFFF);
        shutterBtn.setContentDescription("Scatta foto");
        shutterBtn.setOnClickListener(v -> requestCapture());
        LinearLayout.LayoutParams slp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f);
        slp.setMargins(dp(8), 0, 0, 0);
        row.addView(shutterBtn, slp);
        bottom.addView(row);
        root.addView(bottom, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        holder = surfaceView.getHolder();
        holder.addCallback(this);
    }

    private void setShutterEnabled(boolean enabled) {
        if (shutterBtn == null) return;
        shutterBtn.setEnabled(enabled);
        shutterBtn.setAlpha(enabled ? 1f : 0.55f);
        shutterBtn.setText(enabled ? "Scatta" : "Scatto...");
    }

    private void requestCapture() {
        if (busy || camera == null) {
            if (statusView != null) statusView.setText("Fotocamera non pronta: attendi un istante.");
            return;
        }
        busy = true;
        captureRequested = true;
        setShutterEnabled(false);
        if (statusView != null) statusView.setText("Scatto in corso...");
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        FullScreen.enable(this);
        if (surfaceReady && hasCameraPermission()) startCamera();
    }

    @Override
    protected void onPause() {
        resumed = false;
        stopCamera(true);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        stopCamera(true);
        if (camThread != null) {
            camThread.quitSafely();
            camThread = null;
            camHandler = null;
        }
        super.onDestroy();
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        surfaceReady = true;
        if (resumed && hasCameraPermission()) startCamera();
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        surfaceReady = false;
        stopCamera(false);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_CAMERA_PHOTO) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (surfaceReady && resumed) startCamera();
        } else {
            if (statusView != null) {
                statusView.setTextColor(Ui.RED);
                statusView.setText("Permesso fotocamera necessario per scattare la foto.");
            }
        }
    }

    private void ensureThread() {
        if (camThread == null) {
            camThread = new HandlerThread("terad5100-photo-cam");
            camThread.start();
            camHandler = new Handler(camThread.getLooper());
        }
    }

    private void startCamera() {
        if (camera != null) return;
        ensureThread();
        if (camHandler != null) camHandler.post(this::openCameraOnThread);
    }

    private void stopCamera(boolean wait) {
        Handler h = camHandler;
        if (h == null) return;
        if (wait) {
            final CountDownLatch latch = new CountDownLatch(1);
            boolean posted = h.post(() -> {
                try {
                    releaseCameraOnThread();
                } finally {
                    latch.countDown();
                }
            });
            if (posted) {
                try {
                    latch.await(1800, TimeUnit.MILLISECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        } else {
            h.post(this::releaseCameraOnThread);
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
            if (area > areaAny) {
                areaAny = area;
                bestAny = s;
            }
        }
        if (best43 != null) return best43;
        if (bestAny != null) return bestAny;
        return sizes.get(0);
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

    private void openCameraOnThread() {
        if (camera != null || !surfaceReady || holder == null || !resumed) return;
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
            if (focusModes != null) {
                if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                }
            }
            zoomValue = 0;
            if (p.isZoomSupported()) {
                int maxZoom = p.getMaxZoom();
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
                    } else {
                        zoomValue = Math.min(50, maxZoom);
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
            c.setDisplayOrientation(displayOrientation);
            c.setPreviewDisplay(holder);
            camera = c;
            if (previewW > 0 && previewH > 0) {
                int bufSize = previewW * previewH * ImageFormat.getBitsPerPixel(ImageFormat.NV21) / 8;
                c.addCallbackBuffer(new byte[bufSize]);
                c.setPreviewCallbackWithBuffer(previewCallback);
            }
            c.startPreview();
            runOnUiThread(() -> {
                if (statusView != null) {
                    statusView.setTextColor(Ui.MUTED);
                    statusView.setText("Inquadra il prodotto e tocca Scatta.");
                }
                if (torchBtn != null && torchSupported) torchBtn.setVisibility(View.VISIBLE);
                setShutterEnabled(true);
            });
        } catch (Exception e) {
            if (camera == c) camera = null;
            if (c != null) {
                try {
                    c.release();
                } catch (Exception ignored) {
                }
            }
            final String msg = e.getMessage() == null ? "errore sconosciuto" : e.getMessage();
            runOnUiThread(() -> {
                if (statusView != null) {
                    statusView.setTextColor(Ui.RED);
                    statusView.setText("Fotocamera non disponibile (" + msg + ").");
                }
                if (shutterBtn != null) setShutterEnabled(false);
            });
        }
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

    private void toggleTorch() {
        final boolean next = !torchOn;
        Handler h = camHandler;
        if (h == null) return;
        h.post(() -> {
            Camera c = camera;
            if (c == null) return;
            try {
                Camera.Parameters p = c.getParameters();
                p.setFlashMode(next ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
                c.setParameters(p);
                torchOn = next;
                runOnUiThread(() -> {
                    if (torchBtn != null) {
                        torchBtn.setText(torchOn ? "Torcia ON" : "Torcia");
                        torchBtn.setTextColor(torchOn ? Ui.AMBER : Ui.TEXT);
                    }
                });
            } catch (Exception ignored) {
            }
        });
    }

    private final Camera.PreviewCallback previewCallback = new Camera.PreviewCallback() {
        @Override
        public void onPreviewFrame(byte[] data, Camera cam) {
            if (data == null) return;
            try {
                if (captureRequested && previewW > 0 && previewH > 0) {
                    captureRequested = false;
                    final byte[] frame = data.clone();
                    final int fw = previewW;
                    final int fh = previewH;
                    final int disp = displayOrientation;
                    new Thread(() -> {
                        try {
                            final String dataUrl = PhotoEncoder.encodePreviewFrameJpeg(frame, fw, fh, disp);
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                Intent out = new Intent();
                                out.putExtra(EXTRA_DATA_URL, dataUrl);
                                setResult(RESULT_OK, out);
                                finish();
                            });
                        } catch (Exception e) {
                            runOnUiThread(() -> {
                                busy = false;
                                setShutterEnabled(true);
                                if (statusView != null) {
                                    statusView.setTextColor(Ui.RED);
                                    statusView.setText("Scatto non riuscito: " + (e.getMessage() == null ? "errore" : e.getMessage()));
                                }
                            });
                        }
                    }, "terad5100-photo-encode").start();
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
}
