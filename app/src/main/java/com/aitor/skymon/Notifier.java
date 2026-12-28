package com.aitor.skymon;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Avisos con la app cerrada: al salir se simula hacia delante cuando te va a llamar el Digimon
 * (hambre, fuerza, sueno con la luz encendida) y se programa una alarma para esa hora.
 * Cuando salta, la propia alarma pone el juego al dia, avisa y programa la siguiente.
 */
public class Notifier extends BroadcastReceiver {
    static final String CH = "llamadas_v3";        // canal nuevo: el sonido de un canal no se puede cambiar una vez creado

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.deleteNotificationChannel("llamadas");
        nm.deleteNotificationChannel("llamadas_v2");
        NotificationChannel ch = new NotificationChannel(CH, "Llamadas de tu Digimon", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(android.net.Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.llamada),
                new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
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
        // con la evolucion ya pendiente se avisa una vez (al llegar); antes la alarma volvia cada 2 s y salian decenas de avisos
        if (g.pendingEvolution >= 0) return;
        // copia del estado para simular sin tocar el real
        Game sim = new Game();
        sim.fromJson(g.toJson());
        int clock = Game.clockSec();
        long secs = 0;
        int poops0 = sim.poops, sick0 = sim.sick, cm0 = sim.careMistakes;
        boolean wasCalling = sim.calling != 0;
        for (; secs < 2 * 86400; secs++) {
            clock = (clock + 1) % 86400;
            int ev = sim.secondTick(clock);
            if (sim.calling != 0 && !wasCalling) break;                          // empieza a llamar
            if (sim.calling != 0 && sim.callTimer == 3600) break;               // lleva 1 h llamando: recordatorio
            if (ev == Game.EV_EVOLVED || ev == Game.EV_DIED || sim.pendingEvolution >= 0 || sim.dead != 0) break;
            if (sim.careMistakes > cm0 || (sim.sick != 0 && sick0 == 0)) break;
            if (sim.poops >= 3 && poops0 < 3) break;                            // ya hay 3 cacas
            wasCalling = sim.calling != 0;
        }
        if (secs >= 2 * 86400) return;
        long when = System.currentTimeMillis() + (secs + 2) * 1000;
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);    // sin permiso de alarmas exactas puede llegar unos minutos tarde
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (intent != null && ACTION_REPOST.equals(intent.getAction())) {           // han quitado el aviso de error deslizando: vuelve
            String t = Game.prefs(c).getString("errNotiTitle", null);
            if (t != null) errorNotify(c, t, Game.prefs(c).getString("errNotiText", ""));
            return;
        }
        AlertJob.schedule(c, true);
        Data.load(c);
        Game g = Game.load(c);
        if (!g.hasPet()) return;
        if (intent != null && (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))) {
            g.catchUp(); g.saveQuiet(c); schedule(c, g); return;                    // tras reiniciar el movil o actualizar: reprogramar
        }
        int cm0 = g.careMistakes;
        g.catchUp();
        String name = Data.name(g.id);
        String title = null, text = null;
        int left = Math.max(1, (Game.CALL_TIMEOUT - g.callTimer) / 60);
        if (g.dead != 0) { title = name + " ha muerto…"; text = "Empieza con un huevo nuevo"; }
        else if (g.pendingEvolution >= 0) { title = "¡" + name + " va a digievolucionar!"; text = "Abre Sky-Mon para verlo"; }
        else if (g.careMistakes > cm0) { title = name + " se ha quedado sin atender"; text = "Error de cuidado (" + g.careMistakes + " en total)"; }
        else if (g.calling == 1) { title = name + " tiene hambre"; text = "Dale de comer · quedan " + left + " min antes de un error"; }
        else if (g.calling == 2) { title = name + " necesita fuerza"; text = "Vitaminas o entrénalo · quedan " + left + " min antes de un error"; }
        else if (g.calling == 3) { title = name + " tiene sueño"; text = "Apaga la luz · quedan " + left + " min antes de un error"; }
        else if (g.sick != 0) { title = name + " está enfermo"; text = "Dale la medicina"; }
        else if (g.poops >= 3) { title = name + " ha hecho caca"; text = "Hay " + g.poops + " cacas: límpialas"; }
        g.saveQuiet(c);
        if (g.dead == 0 && g.pendingEvolution < 0 && g.careMistakes > cm0) errorNotify(c, title, text);   // el de error se queda fijo hasta abrir el juego
        else if (title != null && !repeated(c, title)) notify(c, title, text);
        schedule(c, g);
    }

    static final String ACTION_REPOST = "com.aitor.skymon.REPOST_ERROR";
    static final int ERR_ID = 9;

    /** Aviso de error de cuidado: fijo (no se quita deslizando) y, si aun asi lo quitan, vuelve a salir. Lo borra abrir el juego. */
    static void errorNotify(Context c, String title, String text) {
        channels(c);
        Game.prefs(c).edit().putString("errNotiTitle", title).putString("errNotiText", text).apply();
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, ERR_ID, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent del = PendingIntent.getBroadcast(c, ERR_ID, new Intent(c, Notifier.class).setAction(ACTION_REPOST), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(text + " · abre Sky-Mon para quitar este aviso")
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .setDeleteIntent(del)
                .build();
        try { c.getSystemService(NotificationManager.class).notify(ERR_ID, n); } catch (SecurityException ignored) { }
    }

    /** Al abrir el juego: fuera el aviso de error. */
    static void clearError(Context c) {
        Game.prefs(c).edit().remove("errNotiTitle").remove("errNotiText").apply();
        c.getSystemService(NotificationManager.class).cancel(ERR_ID);
    }

    /** El mismo aviso otra vez en menos de 20 min no se manda (evita rafagas si la alarma salta de mas). */
    private static boolean repeated(Context c, String title) {
        android.content.SharedPreferences p = Game.prefs(c);
        long now = System.currentTimeMillis();
        boolean rep = title.equals(p.getString("lastNotiTitle", "")) && now - p.getLong("lastNotiAt", 0) < 20 * 60_000L;
        if (!rep) p.edit().putString("lastNotiTitle", title).putLong("lastNotiAt", now).apply();
        return rep;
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
                .setOnlyAlertOnce(true)          // una sola notificacion: si sigue sin abrir, se actualiza sin volver a sonar ni vibrar
                .setContentIntent(pi)
                .build();
        try { c.getSystemService(NotificationManager.class).notify(1, n); } catch (SecurityException ignored) { }
    }
}
