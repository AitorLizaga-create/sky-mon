package com.aitor.skymon;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Sonidos 8 bits propios, generados al vuelo (onda cuadrada), sin archivos de audio. */
final class Sfx {
    private static final int RATE = 22050;

    /** notas: {frecuencia Hz, duracion ms}; 0 Hz = silencio */
    private static final int[][] TAP = {{1320, 35}};
    private static final int[][] OK = {{880, 60}, {1175, 60}, {1568, 110}};
    private static final int[][] ERROR = {{220, 120}, {165, 160}};
    private static final int[][] TAB = {{988, 30}, {1319, 40}};
    private static final int[][] TRAIN = {{523, 70}, {659, 70}, {784, 70}, {1047, 160}};

    static void tap(Context c) { play(c, TAP); }
    static void ok(Context c) { play(c, OK); }
    static void error(Context c) { play(c, ERROR); }
    static void tab(Context c) { play(c, TAB); }
    static void fanfare(Context c) { play(c, TRAIN); }

    static boolean enabled(Context c) { return c.getSharedPreferences("skymon", 0).getBoolean("sounds", true); }

    private static void play(Context c, int[][] notes) {
        if (!enabled(c)) return;
        new Thread(() -> {
            int total = 0;
            for (int[] n : notes) total += n[1] * RATE / 1000;
            short[] pcm = new short[total];
            int i = 0;
            for (int[] n : notes) {
                int len = n[1] * RATE / 1000;
                for (int k = 0; k < len; k++, i++) {
                    if (n[0] == 0) { pcm[i] = 0; continue; }
                    double ph = (double) k * n[0] / RATE;
                    float env = Math.min(1f, (len - k) / (float) (RATE / 200));   // pequeno fundido al final
                    pcm[i] = (short) (((ph - Math.floor(ph)) < 0.5 ? 1 : -1) * 5200 * env);
                }
            }
            try {
                AudioTrack t = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(pcm.length * 2)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();
                t.write(pcm, 0, pcm.length);
                t.play();
                Thread.sleep(total * 1000L / RATE + 60);
                t.release();
            } catch (Exception ignored) { }
        }).start();
    }
}
