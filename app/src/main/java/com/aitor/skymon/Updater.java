package com.aitor.skymon;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Actualizaciones: cada compilacion en GitHub publica una "release" con el APK (etiqueta build-N).
 * Al abrir la app se mira la ultima; si es mas nueva, se ofrece descargarla e instalarla encima.
 */
final class Updater {
    static final String API = "https://api.github.com/repos/AitorLizaga-create/sky-mon/releases/latest";
    private static long lastCheck;          // la app puede seguir viva en segundo plano: se vuelve a mirar cada 5 min

    static int myVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; } catch (Exception e) { return 0; }
    }

    static void check(Activity a, boolean manual) {
        long now = System.currentTimeMillis();
        if (!manual && now - lastCheck < 5 * 60 * 1000) return;
        lastCheck = now;
        Online.call(API.replace("/releases/latest", ""), "GET", "/releases/latest", null, (ok, err) -> {
            if (a.isFinishing()) return;
            if (err != null || ok == null) { if (manual) Toast.makeText(a, "No he podido mirar si hay actualización", Toast.LENGTH_SHORT).show(); return; }
            int latest = 0;
            try { latest = Integer.parseInt(ok.optString("tag_name").replaceAll("[^0-9]", "")); } catch (Exception ignored) { }
            String url = null;
            JSONArray as = ok.optJSONArray("assets");
            if (as != null) for (int i = 0; i < as.length(); i++) {
                JSONObject x = as.optJSONObject(i);
                if (x != null && x.optString("name").endsWith(".apk")) url = x.optString("browser_download_url");
            }
            int mine = myVersion(a);
            if (latest <= mine || url == null) { if (manual) Toast.makeText(a, "Ya tienes la última versión", Toast.LENGTH_SHORT).show(); return; }
            String notes = ok.optString("body", "").trim();
            final String apk = url;
            new AlertDialog.Builder(a).setTitle("¡Nueva versión de Sky-Mon!")
                    .setMessage((notes.isEmpty() ? "" : notes + "\n\n") + "Tu Digimon no se pierde al actualizar.")
                    .setPositiveButton("Actualizar", (d, w) -> download(a, apk))
                    .setNegativeButton("Luego", null).show();
        });
    }

    private static void download(Activity a, String url) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a).setTitle("Un permiso antes")
                    .setMessage("Para instalar la actualización, activa «Permitir de esta fuente» para Sky-Mon y vuelve. Solo hay que hacerlo una vez.")
                    .setPositiveButton("Abrir ajustes", (d, w) -> a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))))
                    .setNegativeButton("Cancelar", null).show();
            lastCheck = 0;                       // al volver se vuelve a ofrecer
            return;
        }
        DownloadManager dm = a.getSystemService(DownloadManager.class);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url))
                .setTitle("Sky-Mon (actualización)")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, "SkyMon-" + System.currentTimeMillis() + ".apk");
        long id = dm.enqueue(r);
        Toast.makeText(a, "Descargando la actualización…", Toast.LENGTH_SHORT).show();
        Context app = a.getApplicationContext();
        BroadcastReceiver done = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return;
                try { app.unregisterReceiver(this); } catch (Exception ignored) { }
                Uri file = dm.getUriForDownloadedFile(id);
                if (file == null) { Toast.makeText(c, "Falló la descarga", Toast.LENGTH_LONG).show(); return; }
                Intent inst = new Intent(Intent.ACTION_VIEW).setDataAndType(file, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                try { c.startActivity(inst); } catch (Exception e) { Toast.makeText(c, "Abre la descarga desde las notificaciones", Toast.LENGTH_LONG).show(); }
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(done, f, Context.RECEIVER_EXPORTED);
        else app.registerReceiver(done, f);
    }
}
