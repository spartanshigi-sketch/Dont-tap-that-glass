package com.sulpezzo.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/**
 * Sirena (generata al volo, nessun file audio) e vibrazione per la modalità super aggressiva.
 * Suona solo con la suoneria attiva; vibra solo se il telefono non è in silenzioso.
 * Chiede il "focus audio": la maggior parte delle app video/musica si mette in pausa.
 */
final class Siren {

    private static final int SAMPLE_RATE = 22050;
    private static short[] cachedWave;

    private AudioTrack track;
    private AudioFocusRequest focus;
    private AudioManager audio;
    private Vibrator vibrator;

    void start(Context c) {
        if (track != null || vibrator != null) return;
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int mode = audio != null ? audio.getRingerMode() : AudioManager.RINGER_MODE_SILENT;
        if (mode == AudioManager.RINGER_MODE_NORMAL) startSound();
        if (mode != AudioManager.RINGER_MODE_SILENT) startVibration(c);
    }

    void stop() {
        if (track != null) {
            try {
                track.stop();
            } catch (Exception ignored) {
            }
            track.release();
            track = null;
        }
        if (focus != null && audio != null) {
            audio.abandonAudioFocusRequest(focus);
            focus = null;
        }
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (Exception ignored) {
            }
            vibrator = null;
        }
    }

    private void startSound() {
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(change -> {
                    })
                    .build();
            audio.requestAudioFocus(focus);

            short[] wave = wave();
            track = new AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(wave.length * 2)
                    .build();
            track.write(wave, 0, wave.length);
            track.setLoopPoints(0, wave.length, -1);
            track.setVolume(0.8f);
            track.play();
        } catch (Exception e) {
            if (track != null) track.release();
            track = null;
        }
    }

    /**
     * Chiede il focus audio senza suonare nulla: video e musica dell'app sotto di solito si fermano
     * (per la schermata "Sei sicuro?"). Restituisce la richiesta da rilasciare dopo.
     */
    static AudioFocusRequest pauseOthers(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return null;
            AudioFocusRequest r = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setOnAudioFocusChangeListener(change -> {
                    })
                    .build();
            am.requestAudioFocus(r);
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    static void releaseFocus(Context c, AudioFocusRequest r) {
        if (r == null) return;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) am.abandonAudioFocusRequest(r);
    }

    private void startVibration(Context c) {
        try {
            Vibrator v;
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                v = vm != null ? vm.getDefaultVibrator() : null;
            } else {
                v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(VibrationEffect.createWaveform(new long[]{0, 250, 150, 250, 900}, 0));
            vibrator = v;
        } catch (Exception ignored) {
        }
    }

    /**
     * Sirena "wail": sale da 650 a 1350 Hz in un secondo e riscende nel secondo dopo.
     * La fase è normalizzata così il giro si ripete senza clic.
     */
    private static synchronized short[] wave() {
        if (cachedWave != null) return cachedWave;
        int n = SAMPLE_RATE * 2;
        double[] inc = new double[n];
        double total = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double f = t < 1 ? 650 + 700 * t : 1350 - 700 * (t - 1);
            inc[i] = f / SAMPLE_RATE;
            total += inc[i];
        }
        double k = Math.round(total) / total;
        short[] out = new short[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * ph;
            // un po' di armoniche dispari per un suono più "da sirena" e meno da diapason
            double s = 0.75 * Math.sin(a) + 0.2 * Math.sin(3 * a) + 0.05 * Math.sin(5 * a);
            out[i] = (short) (s * 0.6 * Short.MAX_VALUE);
            ph += inc[i] * k;
            if (ph >= 1) ph -= 1;
        }
        cachedWave = out;
        return out;
    }
}
