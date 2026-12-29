package com.aitor.skymon;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

/**
 * Efectos de sonido con SoundPool (res/raw).
 * Menus y eventos: sonidos de Final Fantasy VII Rebirth (ff7_*.ogg, sin modificar; solo pasados a OGG).
 * Golpes y carga de los combates: los clips propios (sfx_*.ogg). Letras y "chin" de la historia: sfx_blip / sfx_chin (sintetizados).
 */
final class Sfx {
    private static SoundPool pool;
    // indices en S
    private static final int TAP = 0, TAB = 1, OK = 2, ERROR = 3, FANFARE = 4, HIT = 5, COIN = 6, WHOOSH = 7, SPECIAL = 8, CRUNCH = 9,
            BEAM = 10, BIGBOOM = 11, BATTLESTART = 12, WIN = 13, LOSE = 14, LEVELUP = 15, ITEMGET = 16, BUY = 17, OPEN = 18, CLOSE = 19,
            EVOLVE = 20, LINK1 = 21, BLIP = 25, CHIN = 26, AURA_ON = 27, CLASH = 28, MASH1 = 29, LIMITMAX = 33, CRYSTAL = 34, TRUENO = 35, SHING = 36, NAVE = 37, ONDA_O = 38, ONDA_S = 39, RAYO_O = 40, RAYO_S = 41, T_GOLPE = 42, T_GOLPE_F = 43, T_SALTO = 44, T_TAJO = 45, T_IMPACTO = 46, T_CHOQUE = 47, T_BUM = 48;
    private static final int[] RES = {R.raw.ff7_tap, R.raw.ff7_tab, R.raw.ff7_ok, R.raw.ff7_error, R.raw.ff7_fanfare, R.raw.sfx_hit,
            R.raw.ff7_coin, R.raw.sfx_whoosh, R.raw.ff7_special, R.raw.sfx_crunch, R.raw.sfx_beam, R.raw.sfx_bigboom, R.raw.ff7_battlestart,
            R.raw.ff7_win, R.raw.ff7_lose, R.raw.ff7_levelup, R.raw.ff7_itemget, R.raw.ff7_buy, R.raw.ff7_open, R.raw.ff7_close,
            R.raw.ff7_evolve, R.raw.ff7_link1, R.raw.ff7_link2, R.raw.ff7_link3, R.raw.ff7_link4, R.raw.sfx_blip, R.raw.sfx_chin,
            R.raw.ff7_aura_on, R.raw.ff7_clash, R.raw.ff7_mash1, R.raw.ff7_mash2, R.raw.ff7_mash3, R.raw.ff7_mash4, R.raw.ff7_limitmax, R.raw.ff7_crystal,
            R.raw.sfx_trueno, R.raw.sfx_shing, R.raw.sfx_nave, R.raw.sfx_onda_omega, R.raw.sfx_onda_sombra, R.raw.sfx_tales_rayo_omega, R.raw.sfx_tales_rayo_sombra,
            R.raw.sfx_tales_golpe, R.raw.sfx_tales_golpe_fuerte, R.raw.sfx_tales_salto, R.raw.sfx_tales_tajo, R.raw.sfx_tales_impacto, R.raw.sfx_tales_choque, R.raw.sfx_tales_bum};
    private static final int[] S = new int[RES.length];

    private static synchronized void init(Context c) {
        if (pool != null) return;
        pool = new SoundPool.Builder().setMaxStreams(8).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        Context a = c.getApplicationContext();
        for (int i = 0; i < RES.length; i++) S[i] = pool.load(a, RES[i], 1);
    }

    static void tap(Context c) { play(c, TAP); }
    static void tab(Context c) { play(c, TAB); }
    static void ok(Context c) { play(c, OK); }
    static void error(Context c) { play(c, ERROR); }
    static void fanfare(Context c) { play(c, FANFARE); }
    static void hit(Context c) { play(c, HIT); }
    static void coin(Context c) { play(c, COIN); }
    static void whoosh(Context c) { play(c, WHOOSH); }
    static void special(Context c) { play(c, SPECIAL); }
    static void crunch(Context c) { play(c, CRUNCH); }
    static void beam(Context c) { play(c, BEAM); }
    static void bigboom(Context c) { play(c, BIGBOOM); }
    static void battleStart(Context c) { play(c, BATTLESTART); }
    static void win(Context c) { play(c, WIN); }
    static void lose(Context c) { play(c, LOSE); }
    static void levelUp(Context c) { play(c, LEVELUP); }
    static void itemGet(Context c) { play(c, ITEMGET); }
    static void buy(Context c) { play(c, BUY); }
    static void open(Context c) { play(c, OPEN); }
    static void close(Context c) { play(c, CLOSE); }
    static void evolve(Context c) { play(c, EVOLVE); }
    /** Cada emblema de la linea de Tales suena con el siguiente toque (step 0..3). */
    static void link(Context c, int step) { play(c, LINK1 + Math.max(0, Math.min(3, step))); }

    /** Cada letra que se escribe en la historia: flojito y con el tono un poco distinto cada vez. */
    static void blip(Context c) {
        if (!enabled(c)) return;
        init(c);
        pool.play(S[BLIP], 0.32f, 0.32f, 0, 0, 0.94f + (float) Math.random() * 0.12f);
    }
    // cinematica de Tales (FF7 Rebirth)
    static void auraOn(Context c) { play(c, AURA_ON); }
    static void clash(Context c) { play(c, CLASH); }
    static void mash(Context c, int i) { play(c, MASH1 + Math.floorMod(i, 4)); }
    static void limitMax(Context c) { play(c, LIMITMAX); }
    static void crystal(Context c) { play(c, CRYSTAL); }
    static void trueno(Context c) { play(c, TRUENO); }
    static void shing(Context c, float rate) { if (!enabled(c)) return; init(c); pool.play(S[SHING], 1f, 1f, 1, 0, rate); }
    /** Rugido de nave en bucle; devuelve el id para pararlo con stopLoop. */
    static int nave(Context c) { if (!enabled(c)) return 0; init(c); return pool.play(S[NAVE], 0.9f, 0.9f, 1, -1, 1f); }
    /** Onda de ataque de Omegamon / de la Sombra. */
    static void ondaOmega(Context c) { play(c, ONDA_O); }
    static void ondaSombra(Context c) { play(c, ONDA_S); }
    /** Ataques del combate (sonidos propios, sintetizados). */
    static void rayoOmega(Context c) { play(c, RAYO_O); }
    static void rayoSombra(Context c) { play(c, RAYO_S); }
    static void talesGolpe(Context c) { play(c, T_GOLPE); }
    static void talesGolpeFuerte(Context c) { play(c, T_GOLPE_F); }
    static void talesSalto(Context c) { play(c, T_SALTO); }
    static void talesTajo(Context c) { play(c, T_TAJO); }
    /** Golpe gordo (explosion + golpe + crujido, comprimido y a tope). */
    static void talesImpacto(Context c) { if (!enabled(c)) return; init(c); pool.play(S[T_IMPACTO], 1f, 1f, 2, 0, 1f); }
    /** Choque de puño/espada contra garras, fuerte. */
    /** Puñetazo: un BUM grave (sin brillo metalico). */
    static void talesBum(Context c) { if (!enabled(c)) return; init(c); pool.play(S[T_BUM], 1f, 1f, 2, 0, 1f); }
    static void talesChoque(Context c) { if (!enabled(c)) return; init(c); pool.play(S[T_CHOQUE], 1f, 1f, 2, 0, 1f); }
    static void stopLoop(int id) { if (pool != null && id != 0) pool.stop(id); }

    /** Al pasar al siguiente bocadillo. */
    static void chin(Context c) { play(c, CHIN); }

    static boolean enabled(Context c) { return c.getSharedPreferences("skymon", 0).getBoolean("sounds", true); }

    private static void play(Context c, int which) {
        if (!enabled(c)) return;
        init(c);
        pool.play(S[which], 0.9f, 0.9f, 1, 0, 1f);
    }

    /** Precarga los sonidos al abrir la app (SoundPool carga en segundo plano). */
    static void preload(Context c) { init(c); }
}
