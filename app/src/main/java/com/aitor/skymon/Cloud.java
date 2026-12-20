package com.aitor.skymon;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

/** Cuenta de Sky-Mon: guarda la partida en tu servidor (SQL Server) para recuperarla en cualquier movil. */
final class Cloud {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Runnable pending;

    static SharedPreferences p(Context c) { return Game.prefs(c); }
    static String name(Context c) { return p(c).getString("acctName", null); }
    static String token(Context c) { return p(c).getString("acctToken", null); }
    static boolean on(Context c) { return token(c) != null; }
    static String server(Context c) { return p(c).getString("server", Online.DEFAULT_SERVER); }

    static void logout(Context c) { p(c).edit().remove("acctName").remove("acctToken").apply(); }

    /** Todo lo que se guarda: el Digimon, la Library, los backups y la hora del juego (igual que la web). */
    static JSONObject bundle(Context c) {
        JSONObject o = new JSONObject();
        try {
            SharedPreferences s = p(c);
            o.put("v", 1);
            o.put("pet", new JSONObject(s.getString("pet", "{}")));
            o.put("got", list(s.getString("got", "")));
            o.put("seen", list(s.getString("seen", "")));
            for (String k : new String[]{"bk0", "bk1"}) { String b = s.getString(k, null); o.put(k, b != null ? new JSONObject(b) : JSONObject.NULL); }
            o.put("clockOffset", s.getInt("clockOffset", 0));
            o.put("social", new JSONObject(s.getString("social", "{}")));
        } catch (Exception ignored) { }
        return o;
    }

    private static JSONArray list(String csv) {
        JSONArray a = new JSONArray();
        for (String x : csv.split(",")) if (!x.isEmpty()) try { a.put(Integer.parseInt(x)); } catch (Exception ignored) { }
        return a;
    }

    private static String csv(JSONArray a) {
        StringBuilder b = new StringBuilder();
        if (a != null) for (int i = 0; i < a.length(); i++) b.append(a.optInt(i)).append(',');
        return b.toString();
    }

    static void apply(Context c, JSONObject o) {
        SharedPreferences.Editor e = p(c).edit();
        JSONObject pet = o.optJSONObject("pet");
        if (pet != null) { try { pet.put("tv", 2); } catch (Exception ignored) { } e.putString("pet", pet.toString()); }
        e.putString("got", csv(o.optJSONArray("got"))).putString("seen", csv(o.optJSONArray("seen")));
        for (String k : new String[]{"bk0", "bk1"}) { JSONObject b = o.optJSONObject(k); if (b != null) e.putString(k, b.toString()); else e.remove(k); }
        JSONObject soc = o.optJSONObject("social");
        if (soc != null) e.putString("social", soc.toString());
        Shop.cache = null;
        int off = o.optInt("clockOffset", 0);
        e.putInt("clockOffset", off);
        Game.clockOffset = off;
        long now = System.currentTimeMillis();
        e.putLong("syncAt", now).putLong("localAt", now).apply();
    }

    static void soon(Context c) {
        if (!on(c)) return;
        Context app = c.getApplicationContext();
        if (pending != null) main.removeCallbacks(pending);
        pending = () -> upload(app, null);
        main.postDelayed(pending, 4000);
    }

    static void upload(Context c, Online.Done done) {
        if (!on(c)) { if (done != null) done.result(null, "Sin cuenta"); return; }
        try {
            Online.call(server(c), "POST", "/api/account/save", new JSONObject().put("data", bundle(c)), token(c), (ok, err) -> {
                if (err == null) p(c).edit().putLong("syncAt", System.currentTimeMillis()).apply();
                else if (err.contains("sesión")) logout(c);
                if (done != null) done.result(ok, err);
            });
        } catch (Exception ignored) { }
    }

    static long serverTime(String iso) {
        if (iso == null || iso.isEmpty() || "null".equals(iso)) return 0;
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return f.parse(iso.length() > 19 ? iso.substring(0, 19) : iso).getTime();
        } catch (Exception e) { return 0; }
    }
}
