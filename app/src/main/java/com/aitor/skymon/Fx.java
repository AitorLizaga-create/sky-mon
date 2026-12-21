package com.aitor.skymon;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Sensacion de juego compartida: vibracion y las opciones de accesibilidad
 * (reducir temblor, reducir destellos, vibracion on/off). Todo se guarda en prefs "skymon".
 */
final class Fx {
    private Fx() { }

    static boolean vibration(Context c) { return Game.prefs(c).getBoolean("vibration", true); }
    static boolean reduceShake(Context c) { return Game.prefs(c).getBoolean("reduceShake", false); }
    static boolean reduceFlash(Context c) { return Game.prefs(c).getBoolean("reduceFlash", false); }

    /** Fuerza del temblor de pantalla: 0 si el jugador lo ha reducido. */
    static float shake(Context c) { return reduceShake(c) ? 0f : 1f; }

    // niveles de la guia game-feel: pequeno (toques, monedas), medio (golpe, acierto), grande (critico, KO, evolucion)
    static void small(Context c) { vibe(c, 12, 60); }
    static void medium(Context c) { vibe(c, 28, 140); }
    static void large(Context c) { vibe(c, 70, 255); }

    private static void vibe(Context c, long ms, int amp) {
        if (!vibration(c)) return;
        try {
            Vibrator v = c.getSystemService(Vibrator.class);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, v.hasAmplitudeControl() ? amp : VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignored) { }
    }

    // ---- curvas (easing)
    static float clamp01(float x) { return x < 0 ? 0 : x > 1 ? 1 : x; }
    static float easeOut(float x) { x = clamp01(x); return 1 - (1 - x) * (1 - x) * (1 - x); }
    static float easeIn(float x) { x = clamp01(x); return x * x * x; }
    /** Sobrepasa un poco y vuelve (para "pops"). */
    static float backOut(float x) { x = clamp01(x) - 1; float s = 1.70158f; return x * x * ((s + 1) * x + s) + 1; }

    /** Temblor suave a partir de un "trauma" 0..1 que decae solo: sumas de senos, no ruido aleatorio. */
    static final class Shake {
        float trauma;
        private long last;
        private float t;
        float ox, oy;

        void add(float amount) { if (trauma <= 0) last = android.os.SystemClock.uptimeMillis(); trauma = Math.min(1f, trauma + amount); }

        /** Llamar una vez por fotograma con el tiempo real (sigue decayendo aunque el combate este en pausa de impacto). */
        void update(long now, float maxPx, float strength) {
            if (trauma <= 0) { ox = oy = 0; return; }
            float dt = Math.min(0.1f, (now - last) / 1000f);
            last = now;
            trauma = Math.max(0f, trauma - 1.6f * dt);
            t += dt * 30f;
            float s = trauma * trauma * strength;
            ox = maxPx * s * (float) Math.sin(t * 1.7f);
            oy = maxPx * 0.66f * s * (float) Math.sin(t * 2.3f);
            if (trauma <= 0) ox = oy = 0;          // vuelve justo a su sitio
        }
    }
}
