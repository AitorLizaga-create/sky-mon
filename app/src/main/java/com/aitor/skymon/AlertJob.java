package com.aitor.skymon;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Con la app cerrada pregunta al servidor cada minuto o dos (Android lo espacia mas si el movil esta en reposo)
 * si alguien te ha mencionado con @ en tus guilds o te ha retado, y lo avisa en la barra del movil.
 */
public class AlertJob extends JobService {
    static final int JOB_ID = 77;
    static final String CH = "social_v1";
    static volatile boolean appVisible;          // con la app delante no avisa (ya lo ves dentro)

    static void schedule(Context c, boolean soon) {
        if (!Cloud.on(c)) return;
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        JobInfo ji = new JobInfo.Builder(JOB_ID, new ComponentName(c, AlertJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(soon ? 5_000 : 60_000)
                .setOverrideDeadline(soon ? 30_000 : 180_000)
                .setPersisted(true)                                     // sigue tras reiniciar el movil
                .build();
        try { js.schedule(ji); } catch (Exception ignored) { }
    }

    static void channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "Guild: menciones y retos", NotificationManager.IMPORTANCE_HIGH);
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 200, 120, 200});
        nm.createNotificationChannel(ch);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try { check(getApplicationContext()); } catch (Exception ignored) { }
            schedule(getApplicationContext(), false);
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }

    static void check(Context c) throws Exception {
        String tok = Cloud.token(c), me = Cloud.name(c);
        if (tok == null || me == null) return;
        SharedPreferences p = Game.prefs(c);
        long since = p.getLong("alertSince", 0);
        String server = p.getString("server", Online.DEFAULT_SERVER);
        HttpURLConnection h = (HttpURLConnection) new URL(server + "/api/social/alerts?since=" + since).openConnection();
        h.setConnectTimeout(8000); h.setReadTimeout(10000);
        h.setRequestProperty("Authorization", "Bearer " + tok);
        if (h.getResponseCode() >= 400) return;
        InputStream in = h.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096]; int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        JSONObject r = new JSONObject(bo.toString("UTF-8"));
        long last = r.optLong("last", since);
        p.edit().putLong("alertSince", Math.max(since, last)).apply();
        JSONArray al = r.optJSONArray("alerts");
        if (al == null || appVisible) return;
        for (int i = 0; i < al.length(); i++) {
            JSONObject a = al.optJSONObject(i);
            String from = a.optString("from"), gname = a.optString("groupName");
            int gid = a.optInt("group");
            if (a.optInt("kind") == 1) {
                // reto: al tocar entra en la sala si aun sigue abierta
                Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra("joinCode", a.optString("body")).putExtra("joinFrom", from);
                post(c, 3000 + (int) (a.optLong("id") % 1000), "⚔ " + from + " te reta", "En " + gname + " · toca rápido para aceptar el combate", open);
            } else {
                String body = a.optString("body");
                Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("openGroup", gid);
                post(c, 2000 + gid % 1000, from + " te ha mencionado en " + gname, body, open);
            }
        }
    }

    static void post(Context c, int id, String title, String text, Intent open) {
        channel(c);
        PendingIntent pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification no = new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
        try { c.getSystemService(NotificationManager.class).notify(id, no); } catch (SecurityException ignored) { }
    }
}
