package com.aitor.skymon;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Avisos con la app cerrada: al salir se simula hacia delante cuando te va a llamar el Digimon
 * (hambre, fuerza, sueno con la luz encendida) y se programa una alarma para esa hora.
 * Cuando salta, la propia alarma pone el juego al dia, avisa y programa la siguiente.
 */
public class Notifier extends BroadcastReceiver {
    static final String CH = "llamadas";

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "Llamadas de tu Digimon", NotificationManager.IMPORTANCE_HIGH);
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 300, 150, 300, 150, 600});
        nm.createNotificationChannel(ch);
    }

    /** Programa la alarma para el proximo evento importante (como mucho 2 dias hacia delante). */
    static void schedule(Context c, Game g) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, Notifier.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (!g.hasPet() || g.dead != 0 || g.frozen != 0) return;
        // copia del estado para simular sin tocar el real
        Game sim = new Game();
        sim.fromJson(g.toJson());
        int clock = Game.clockSec();
        long secs = 0;
        boolean wasCalling = sim.calling != 0;
        for (; secs < 2 * 86400; secs++) {
            clock = (clock + 1) % 86400;
            int ev = sim.secondTick(clock);
            if ((sim.calling != 0 && !wasCalling) || ev == Game.EV_EVOLVED || ev == Game.EV_DIED || ev == Game.EV_CARE_MISTAKE) break;
            wasCalling = sim.calling != 0;
            if (sim.sick != 0 && g.sick == 0) break;
        }
        if (secs >= 2 * 86400) return;
        long when = System.currentTimeMillis() + (secs + 2) * 1000;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        Data.load(c);
        Game g = Game.load(c);
        if (!g.hasPet()) return;
        g.catchUp();
        String name = Data.name(g.id);
        String title = null, text = null;
        if (g.dead != 0) { title = name + " ha muerto…"; text = "Empieza con un huevo nuevo"; }
        else if (g.pendingEvolution >= 0) { title = "¡" + name + " va a digievolucionar!"; text = "Abre Sky-Mon para verlo"; }
        else if (g.calling == 1) { title = name + " tiene hambre"; text = "Dale de comer"; }
        else if (g.calling == 2) { title = name + " necesita fuerza"; text = "Dale vitaminas o entrénalo"; }
        else if (g.calling == 3) { title = name + " tiene sueño"; text = "Apaga la luz"; }
        else if (g.sick != 0) { title = name + " está enfermo"; text = "Dale la medicina"; }
        g.save(c);
        if (title != null) notify(c, title, text);
        schedule(c, g);
    }

    static void notify(Context c, String title, String text) {
        channels(c);
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
        try { c.getSystemService(NotificationManager.class).notify(1, n); } catch (SecurityException ignored) { }
    }
}
