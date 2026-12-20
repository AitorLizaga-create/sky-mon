package com.aitor.skymon;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Habla con el servidor de salas (tu servidor de casa) para los combates online con codigo de 6 digitos. */
final class Online {
    static final String DEFAULT_SERVER = "https://skycueva.abrdns.com:8790";

    interface Done { void result(JSONObject ok, String error); }

    private static final Handler main = new Handler(Looper.getMainLooper());

    static void call(String server, String method, String path, JSONObject body, Done done) { call(server, method, path, body, null, done); }

    static void call(String server, String method, String path, JSONObject body, String token, Done done) {
        new Thread(() -> {
            JSONObject res = null; String err = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(server + path).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(8000);
                c.setRequestMethod(method);
                if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
                if (body != null) {
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    OutputStream o = c.getOutputStream();
                    o.write(body.toString().getBytes("UTF-8"));
                    o.close();
                }
                int code = c.getResponseCode();
                InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096]; int n;
                if (in != null) { while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close(); }
                JSONObject j = new JSONObject(bo.size() > 0 ? bo.toString("UTF-8") : "{}");
                if (code < 400) res = j; else err = j.optString("error", "Error " + code);
            } catch (Exception e) {
                err = "No conecto con el servidor";
            }
            final JSONObject r = res; final String e = err;
            main.post(() -> done.result(r, e));
        }).start();
    }

    static JSONObject pet(Game g) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", g.id); o.put("level", g.level); o.put("strength", g.strength);
            o.put("training", g.training); o.put("sick", g.sick); o.put("name", Data.name(g.id));
        } catch (Exception ignored) { }
        return o;
    }
}
