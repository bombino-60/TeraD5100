package it.terad5100;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.HashMap;
import java.util.Map;

/**
 * Bip del cicalino e vibrazione dell'emulatore, secondo il manuale:
 *  - trasmissione riuscita / fine trasmissione: bip (alto) e LED verde 1 volta;
 *  - trasmissione non riuscita o memoria piena: 3 bip a bassa frequenza + LED verde 3 volte;
 *  - modalita' memorizzazione: breve bip da basso ad alto;
 *  - comandi di configurazione: 2 bip di conferma.
 * Il volume dipende dall'impostazione "Volume del cicalino" (Off/Basso/Medio/Alto).
 */
final class Feedback {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Integer, ToneGenerator> tones = new HashMap<Integer, ToneGenerator>();
    private final Context ctx;

    Feedback(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    static int gainFor(String buzzer) {
        if ("off".equals(buzzer)) return 0;
        if ("low".equals(buzzer)) return 40;
        if ("medium".equals(buzzer)) return 70;
        return 100;
    }

    private ToneGenerator tone(int gain) {
        ToneGenerator t = tones.get(gain);
        if (t == null) {
            try {
                t = new ToneGenerator(AudioManager.STREAM_MUSIC, gain);
                tones.put(gain, t);
            } catch (Exception e) {
                t = null;
            }
        }
        return t;
    }

    private void beep(int gain, int toneType, int durationMs, long delayMs) {
        if (gain <= 0) return;
        Runnable r = () -> {
            try {
                ToneGenerator t = tone(gain);
                if (t != null) t.startTone(toneType, durationMs);
            } catch (Exception ignored) {
            }
        };
        if (delayMs <= 0) handler.post(r);
        else handler.postDelayed(r, delayMs);
    }

    void play(String beep, String buzzer, boolean vibrate) {
        int gain = gainFor(buzzer);
        if ("ok".equals(beep)) {
            beep(gain, ToneGenerator.TONE_PROP_BEEP, 140, 0);
        } else if ("config".equals(beep)) {
            beep(gain, ToneGenerator.TONE_PROP_BEEP, 70, 0);
            beep(gain, ToneGenerator.TONE_PROP_BEEP, 70, 110);
        } else if ("stored".equals(beep)) {
            // breve segnale acustico da basso ad alto
            beep(gain, ToneGenerator.TONE_PROP_BEEP2, 80, 0);
            beep(gain, ToneGenerator.TONE_PROP_BEEP, 110, 95);
        } else if ("error".equals(beep)) {
            // 3 bip a bassa frequenza
            beep(gain, ToneGenerator.TONE_PROP_BEEP2, 220, 0);
            beep(gain, ToneGenerator.TONE_PROP_BEEP2, 220, 270);
            beep(gain, ToneGenerator.TONE_PROP_BEEP2, 220, 540);
        } else if ("pair".equals(beep)) {
            beep(gain, ToneGenerator.TONE_PROP_ACK, 200, 0);
        }
        if (vibrate) vibrate(("error".equals(beep) || "stored".equals(beep)) ? 90 : 40);
    }

    void vibrate(long ms) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(ms);
            }
        } catch (Exception ignored) {
        }
    }

    void release() {
        handler.removeCallbacksAndMessages(null);
        for (ToneGenerator t : tones.values()) {
            try {
                t.release();
            } catch (Exception ignored) {
            }
        }
        tones.clear();
    }
}
