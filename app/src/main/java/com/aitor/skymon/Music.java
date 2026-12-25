package com.aitor.skymon;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

/**
 * Musica de la historia y bucles largos (el aura de la cinematica). Van con MediaPlayer porque son largos para el
 * SoundPool. Respetan el ajuste de sonido de la app.
 */
final class Music {
    private Music() { }
    private static MediaPlayer song, aura;
    private static int songRes;
    private static final Handler h = new Handler(Looper.getMainLooper());

    /** Empieza (en bucle) una cancion; si ya suena esa, no hace nada. */
    static void song(Context c, int res) {
        if (!Sfx.enabled(c)) return;
        if (song != null && songRes == res) return;
        stopSongNow();
        try {
            song = MediaPlayer.create(c.getApplicationContext(), res);
            if (song == null) return;
            songRes = res;
            song.setLooping(true);
            song.setVolume(0.75f, 0.75f);
            song.start();
        } catch (Exception e) { song = null; }
    }

    /** Baja el volumen poco a poco y la para. */
    static void stopSong() {
        final MediaPlayer m = song;
        if (m == null) return;
        song = null; songRes = 0;
        final long t0 = System.currentTimeMillis();
        h.post(new Runnable() {
            @Override public void run() {
                float k = 1 - (System.currentTimeMillis() - t0) / 1200f;
                try {
                    if (k <= 0) { m.stop(); m.release(); return; }
                    m.setVolume(0.75f * k, 0.75f * k);
                } catch (Exception e) { return; }
                h.postDelayed(this, 50);
            }
        });
    }

    private static void stopSongNow() {
        if (song != null) { try { song.stop(); song.release(); } catch (Exception ignored) { } }
        song = null; songRes = 0;
    }

    /** Zumbido de aura en bucle (cinematica). */
    static void aura(Context c, boolean on) {
        if (on) {
            if (aura != null || !Sfx.enabled(c)) return;
            try {
                aura = MediaPlayer.create(c.getApplicationContext(), R.raw.ff7_aura_loop);
                if (aura == null) return;
                aura.setLooping(true);
                aura.setVolume(1f, 1f);
                aura.start();
            } catch (Exception e) { aura = null; }
        } else if (aura != null) {
            try { aura.stop(); aura.release(); } catch (Exception ignored) { }
            aura = null;
        }
    }

    static void pauseAll() {
        try { if (song != null && song.isPlaying()) song.pause(); } catch (Exception ignored) { }
        try { if (aura != null && aura.isPlaying()) aura.pause(); } catch (Exception ignored) { }
    }

    static void resumeAll() {
        try { if (song != null && !song.isPlaying()) song.start(); } catch (Exception ignored) { }
        try { if (aura != null && !aura.isPlaying()) aura.start(); } catch (Exception ignored) { }
    }

    static void stopAll() { stopSongNow(); aura(null, false); }
}
