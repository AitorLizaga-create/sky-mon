package com.aitor.skymon;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

/** Efectos de sonido 8 bits (clips en res/raw) con SoundPool. */
final class Sfx {
    private static SoundPool pool;
    private static int sTap, sTab, sOk, sError, sFanfare, sHit, sCoin, sWhoosh, sLink, sSpecial, sCrunch, sBeam, sBigboom;

    private static synchronized void init(Context c) {
        if (pool != null) return;
        pool = new SoundPool.Builder().setMaxStreams(6).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        Context a = c.getApplicationContext();
        sTap = pool.load(a, R.raw.sfx_tap, 1);
        sTab = pool.load(a, R.raw.sfx_tab, 1);
        sOk = pool.load(a, R.raw.sfx_ok, 1);
        sError = pool.load(a, R.raw.sfx_error, 1);
        sFanfare = pool.load(a, R.raw.sfx_fanfare, 1);
        sHit = pool.load(a, R.raw.sfx_hit, 1);
        sCoin = pool.load(a, R.raw.sfx_coin, 1);
        sWhoosh = pool.load(a, R.raw.sfx_whoosh, 1);
        sLink = pool.load(a, R.raw.sfx_link, 1);
        sSpecial = pool.load(a, R.raw.sfx_special, 1);
        sCrunch = pool.load(a, R.raw.sfx_crunch, 1);
        sBeam = pool.load(a, R.raw.sfx_beam, 1);
        sBigboom = pool.load(a, R.raw.sfx_bigboom, 1);
    }

    static void tap(Context c) { play(c, 0); }
    static void tab(Context c) { play(c, 1); }
    static void ok(Context c) { play(c, 2); }
    static void error(Context c) { play(c, 3); }
    static void fanfare(Context c) { play(c, 4); }
    static void hit(Context c) { play(c, 5); }
    static void coin(Context c) { play(c, 6); }
    static void whoosh(Context c) { play(c, 7); }
    static void special(Context c) { play(c, 9); }
    static void crunch(Context c) { play(c, 10); }
    static void beam(Context c) { play(c, 11); }
    static void bigboom(Context c) { play(c, 12); }
    /** Blip de la linea de Tales: cada emblema suena un poco mas agudo (step 0..4). */
    static void link(Context c, int step) {
        if (!enabled(c)) return;
        init(c);
        pool.play(sLink, 0.8f, 0.8f, 1, 0, Math.min(2f, 1f + step * 0.12f));
    }

    static boolean enabled(Context c) { return c.getSharedPreferences("skymon", 0).getBoolean("sounds", true); }

    private static void play(Context c, int which) {
        if (!enabled(c)) return;
        init(c);
        int id = new int[]{sTap, sTab, sOk, sError, sFanfare, sHit, sCoin, sWhoosh, sLink, sSpecial, sCrunch, sBeam, sBigboom}[which];
        pool.play(id, 0.9f, 0.9f, 1, 0, 1f);
    }

    /** Precarga los sonidos al abrir la app (SoundPool carga en segundo plano). */
    static void preload(Context c) { init(c); }
}
