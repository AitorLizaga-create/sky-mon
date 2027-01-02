package com.aitor.skymon;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Parte social de Sky-Mon: nivel de cuenta, titulos, logros, modo Arcade con rangos, monedas,
 * ranking mundial, amigos y grupos (chat, retos y el "mundillo" donde se juntan los Digimon del grupo).
 */
final class Social {
    static int BG = Theme.BG, CARD = Theme.CARD, ACCENT = 0xFF7FE3B0, TEXT2 = 0xFF9FB3D9;
    static final int GOLD = 0xFFFFE066;
    private static final Random rnd = new Random();

    // =============================================================== datos locales (van en la copia de la cuenta)
    static JSONObject st(Context c) {
        try { return new JSONObject(Game.prefs(c).getString("social", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static void save(Context c, JSONObject o) {
        Game.prefs(c).edit().putString("social", o.toString()).putLong("localAt", System.currentTimeMillis()).apply();
        Shop.cache = null;
        Cloud.soon(c);
    }

    static int get(Context c, String k) { return st(c).optInt(k, 0); }

    static void add(Context c, String k, int n) {
        JSONObject o = st(c);
        try { o.put(k, o.optInt(k, 0) + n); } catch (Exception ignored) { }
        save(c, o);
    }

    static void max(Context c, String k, int v) {
        JSONObject o = st(c);
        if (o.optInt(k, 0) >= v) return;
        try { o.put(k, v); } catch (Exception ignored) { }
        save(c, o);
    }

    // =============================================================== nivel de cuenta
    /** Suma de los niveles de todos tus Digimon: los que ya tuviste, el actual y los del Backup. */
    static int accountLevel(Context c, Game g) {
        int n = get(c, "lvlPast") + (g.hasPet() ? g.level : 0);
        for (String k : new String[]{"bk0", "bk1"}) {
            String raw = Game.prefs(c).getString(k, null);
            if (raw != null) try { n += new JSONObject(raw).optInt("level", 0); } catch (Exception ignored) { }
        }
        return n;
    }

    /** Llamar antes de cambiar de Digimon (huevo nuevo / empezar de nuevo): su nivel queda sumado para siempre. */
    static void retirePet(Context c, Game g) { if (g.hasPet()) add(c, "lvlPast", g.level); }

    // =============================================================== monedas y rangos
    static int coins(Context c) { return get(c, "coins"); }

    /** Monedas de un combate: 5 si pierdes; si ganas de 10 a 20 segun lo fuerte que era el rival. */
    static int battleCoins(Context c, Game g, int enemy, boolean win) {
        int n;
        if (!win) n = 5;
        else {
            Data.Digi e = Data.digi(enemy);
            int diff = (e != null ? e.stage : 0) - g.stage();
            n = Math.max(10, Math.min(20, 12 + diff * 4 + rnd.nextInt(4)));
        }
        add(c, "coins", n);
        return n;
    }

    static final int[] RANK_AT = {0, 100, 250, 500, 800, 1200, 1700, 2300, 3000, 4000, 5200, 6500, 8000};
    static final String[] RANK = {"Tálaco 1", "Tálaco 2", "Tálaco 3", "Bronce 1", "Bronce 2", "Bronce 3", "Plata 1", "Plata 2", "Plata 3",
            "Oro 1", "Oro 2", "Oro 3", "Digi Top"};
    static final int[] RANK_COLOR = {0xFF9C8B7A, 0xFF9C8B7A, 0xFF9C8B7A, 0xFFCD7F32, 0xFFCD7F32, 0xFFCD7F32, 0xFFC9D3DE, 0xFFC9D3DE, 0xFFC9D3DE,
            0xFFFFC93C, 0xFFFFC93C, 0xFFFFC93C, 0xFF7FE3B0};

    static int rankIndex(int points) { int r = 0; for (int i = 0; i < RANK_AT.length; i++) if (points >= RANK_AT[i]) r = i; return r; }
    static String rankName(int points) { return RANK[rankIndex(points)]; }

    // =============================================================== logros y titulos
    // id, nombre, como se consigue, titulo que desbloquea
    static final String[][] ACH = {
            {"egg", "Primer huevo", "Haz nacer tu primer Digimon", "Novato digital"},
            {"evo", "¡Digievolución!", "Digievoluciona por primera vez", "Domador"},
            {"adult", "Adulto", "Llega a Adulto", "Entrenador"},
            {"perfect", "Perfecto", "Llega a Perfecto", "Entrenador de élite"},
            {"ultimate", "Definitivo", "Llega a Definitivo", "Leyenda en ciernes"},
            {"super", "Super Definitivo", "Llega a Super Definitivo", "Señor digital"},
            {"warp", "Warp", "Haz una Warp Digievolución", "Saltador del tiempo"},
            {"jogress", "Jogress", "Haz un Jogress con un amigo", "Corazones unidos"},
            {"armor", "Armor", "Haz una Armor Digievolución", "Portador del Digimental"},
            {"win10", "Peleón", "Gana 10 combates", "Peleón"},
            {"win100", "Imparable", "Gana 100 combates", "Imparable"},
            {"perfect10", "Perfeccionista", "Saca 10 entrenamientos PERFECTOS", "Perfeccionista"},
            {"arc10", "Escalador", "Llega al rival 10 del Arcade", "Escalador"},
            {"arc30", "Campeón Arcade", "Completa los 30 rivales del Arcade", "Campeón Arcade"},
            {"gold", "Oro", "Llega a rango Oro", "Gladiador dorado"},
            {"top", "Digi Top", "Llega a Digi Top", "Digi Top"},
            {"lib25", "Coleccionista", "Consigue 25 Digimon en la Library", "Coleccionista"},
            {"lib100", "Enciclopedia", "Consigue 100 Digimon en la Library", "Enciclopedia digital"},
            {"zone5", "Explorador", "Supera 5 zonas del mapa", "Explorador"},
            {"zoneAll", "Conquistador", "Supera todas las zonas", "Conquistador"},
            {"friends5", "Sociable", "Ten 5 amigos", "Sociable"},
            {"group", "Líder", "Crea un grupo", "Líder de grupo"},
            {"lvl50", "Veterano", "Nivel de cuenta 50", "Veterano"},
            {"lvl200", "Maestro", "Nivel de cuenta 200", "Maestro Digimon"},
    };

    static boolean unlocked(Context c, Game g, String id, JSONObject s, int libGot) {
        int maxStage = s.optInt("maxStage", 0), pts = s.optInt("arcPoints", 0);
        switch (id) {
            case "egg": return s.optInt("eggs", 0) > 0 || g.hasPet();
            case "evo": return s.optInt("evos", 0) > 0;
            case "adult": return maxStage >= 3;
            case "perfect": return maxStage >= 4;
            case "ultimate": return maxStage >= 5;
            case "super": return maxStage >= 6;
            case "warp": return s.optInt("warps", 0) > 0;
            case "jogress": return s.optInt("jogress", 0) > 0;
            case "armor": return s.optInt("armors", 0) > 0;
            case "win10": return s.optInt("wins", 0) >= 10;
            case "win100": return s.optInt("wins", 0) >= 100;
            case "perfect10": return s.optInt("perfects", 0) >= 10;
            case "arc10": return s.optInt("arcBest", 0) >= 10;
            case "arc30": return s.optInt("arcClears", 0) > 0;
            case "gold": return pts >= RANK_AT[9];
            case "top": return pts >= RANK_AT[12];
            case "lib25": return libGot >= 25;
            case "lib100": return libGot >= 100;
            case "zone5": return g.areaUnlocked >= 5;
            case "zoneAll": return g.areaUnlocked >= Data.areas.size() - 1 && s.optInt("lastBoss", 0) > 0;
            case "friends5": return s.optInt("friends", 0) >= 5;
            case "group": return s.optInt("groups", 0) > 0;
            case "lvl50": return accountLevel(c, g) >= 50;
            case "lvl200": return accountLevel(c, g) >= 200;
        }
        return false;
    }

    static int libGot(Context c) {
        int n = 0;
        for (String x : Game.prefs(c).getString("got", "").split(",")) if (!x.isEmpty()) n++;
        return n;
    }

    static List<String> unlockedIds(Context c, Game g) {
        JSONObject s = st(c);
        int lib = libGot(c);
        List<String> out = new ArrayList<>();
        for (String[] a : ACH) if (unlocked(c, g, a[0], s, lib)) out.add(a[0]);
        return out;
    }

    /** Mira si hay logros nuevos y los anuncia. */
    static void checkAchievements(MainActivity a) {
        JSONObject s = st(a);
        JSONArray seen = s.optJSONArray("achSeen");
        List<String> old = new ArrayList<>();
        if (seen != null) for (int i = 0; i < seen.length(); i++) old.add(seen.optString(i));
        List<String> now = unlockedIds(a, a.game);
        for (String id : now)
            if (!old.contains(id))
                for (String[] x : ACH) if (x[0].equals(id)) a.say("🏆 Logro: " + x[1] + " (título «" + x[3] + "»)", true);
        if (now.size() != old.size()) {
            try { s.put("achSeen", new JSONArray(now)); } catch (Exception ignored) { }
            save(a, s);
        }
        profileSoon(a);
    }

    // eventos que cuentan para los logros
    static void onEvolved(MainActivity a, int from, int to, String title) {
        JSONObject s = st(a);
        try {
            s.put("evos", s.optInt("evos", 0) + 1);
            if (title.contains("Warp")) s.put("warps", s.optInt("warps", 0) + 1);
            if (title.contains("Jogress")) s.put("jogress", s.optInt("jogress", 0) + 1);
            if (title.contains("Armor")) s.put("armors", s.optInt("armors", 0) + 1);
            Data.Digi d = Data.digi(to);
            if (d != null) s.put("maxStage", Math.max(s.optInt("maxStage", 0), d.stage));
        } catch (Exception ignored) { }
        save(a, s);
        checkAchievements(a);
    }

    static void onBattle(MainActivity a, boolean win) { if (win) add(a, "wins", 1); checkAchievements(a); }

    // =============================================================== perfil en el servidor (ranking y mundillo)
    private static Runnable pendingProfile;

    static void profileSoon(MainActivity a) {
        if (!Cloud.on(a)) return;
        if (pendingProfile != null) a.handler.removeCallbacks(pendingProfile);
        pendingProfile = () -> sendProfile(a);
        a.handler.postDelayed(pendingProfile, 3000);
    }

    static void sendProfile(MainActivity a) {
        try {
            JSONObject s = st(a);
            JSONObject b = new JSONObject()
                    .put("level", accountLevel(a, a.game)).put("title", s.optString("title", ""))
                    .put("achievements", new JSONArray(unlockedIds(a, a.game)))
                    .put("points", s.optInt("arcPoints", 0)).put("wins", s.optInt("arcWins", 0)).put("coins", s.optInt("coins", 0))
                    .put("digi", a.game.hasPet() && a.game.dead == 0 ? a.game.id : JSONObject.NULL).put("digiLevel", a.game.level)
                    .put("stats", myStats(a));
            call(a, "POST", "/api/social/profile", b, (ok, err) -> {
                int gift = ok != null ? ok.optInt("gift", 0) : 0;
                if (gift != 0) {
                    add(a, "coins", gift);
                    toast(a, "🎁 Has recibido " + gift + " monedas", true);
                    if (page != null && page.isShown()) refreshPage(a);
                }
            });
        } catch (Exception ignored) { }
    }

    static void call(MainActivity a, String method, String path, JSONObject body, Online.Done done) {
        Online.call(a.server(), method, path, body, Cloud.token(a), done);
    }

    // =============================================================== la pestana Social
    static LinearLayout page;

    static View buildPage(MainActivity a) {
        ScrollView sv = new ScrollView(a);
        page = a.column();
        sv.addView(page);
        return sv;
    }

    static void refreshPage(MainActivity a) {
        LinearLayout l = page;
        l.removeAllViews();
        float d = a.d;
        JSONObject s = st(a);
        int pts = s.optInt("arcPoints", 0), ri = rankIndex(pts);
        l.addView(a.title("Social"));
        // ---- tarjeta de perfil
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        GradientDrawable bg = a.round(Theme.CARD, 20);
        bg.setStroke((int) (2 * d), RANK_COLOR[ri]);
        card.setBackground(bg);
        TextView nm = new TextView(a);
        nm.setText(Cloud.name(a));
        nm.setTextColor(Color.WHITE); nm.setTextSize(24); nm.setTypeface(Theme.font());
        card.addView(nm);
        String title = s.optString("title", "");
        TextView tt = new TextView(a);
        tt.setText(title.isEmpty() ? "Sin título (elige uno abajo)" : "«" + title + "»");
        tt.setTextColor(title.isEmpty() ? TEXT2 : GOLD); tt.setTextSize(14); tt.setTypeface(Theme.font());
        card.addView(tt);
        TextView info = new TextView(a);
        int next = ri + 1 < RANK_AT.length ? RANK_AT[ri + 1] : -1;
        info.setText("⭐ Nivel de cuenta " + accountLevel(a, a.game)
                + "\n🏅 " + RANK[ri] + "  ·  " + pts + " puntos" + (next > 0 ? " (siguiente a " + next + ")" : "")
                + "\n⚔ Combates Arcade ganados " + s.optInt("arcWins", 0) + "  ·  mejor racha " + s.optInt("arcBest", 0) + "/30"
                + "\n🪙 " + s.optInt("coins", 0) + " monedas  ·  🏆 " + unlockedIds(a, a.game).size() + "/" + ACH.length + " logros");
        info.setTextColor(0xFFE4ECFF); info.setTextSize(14); info.setLineSpacing(4 * d, 1f);
        info.setPadding(0, (int) (8 * d), 0, 0);
        card.addView(info);
        card.setLayoutParams(a.wrap());
        l.addView(card);
        l.addView(a.button("👤 Mi perfil y foto", 0xFF2E5B8A, v -> showProfile(a)));
        l.addView(a.button("🪪 Mi tarjeta de Tamer", 0xFF5B3A8A, v -> TamerCard.show(a)));
        LinearLayout row = new LinearLayout(a);
        row.addView(a.button("🏷 Título", Theme.BTN, v -> chooseTitle(a)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(a.button("🏆 Logros", Theme.BTN, v -> showAchievements(a)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(a.button("🌍 Top", Theme.BTN, v -> showTop(a)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        l.addView(row);
        // ---- amigos y grupos (se cargan del servidor)
        l.addView(a.section("Amigos"));
        LinearLayout friends = new LinearLayout(a);
        friends.setOrientation(LinearLayout.VERTICAL);
        l.addView(friends);
        l.addView(a.button("➕ Añadir amigo por nombre", 0xFF2E8A5B, v -> addFriend(a)));
        l.addView(a.note("Monedas: cada combate da de 10 a 20 si ganas (más contra rivales más fuertes) y 5 si pierdes. Tu guild está en el botón Guild de abajo."));
        loadFriends(a, friends);
        sendProfile(a);
    }

    static View personRow(MainActivity a, JSONObject p, String extra) {
        float d = a.d;
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
        r.setBackground(a.round(CARD, 14));
        ImageView iv = new ImageView(a);
        int digi = p.isNull("digi") ? -1 : p.optInt("digi", -1);
        Bitmap b = digi >= 0 ? Data.icon(a, digi) : null;
        if (b != null) iv.setImageDrawable(Data.crisp(a, b));
        loadAvatar(a, p.optString("name"), iv);
        r.addView(iv, new LinearLayout.LayoutParams((int) (46 * d), (int) (46 * d)));
        TextView t = new TextView(a);
        String title = p.optString("title", "");
        t.setText(p.optString("name") + (title.isEmpty() || "null".equals(title) ? "" : "  «" + title + "»")
                + "\n⭐ " + p.optInt("level", 0) + "  ·  🏅 " + rankName(p.optInt("points", 0)) + (extra != null ? "  " + extra : ""));
        t.setTextColor(Theme.TEXT); t.setTextSize(14);
        t.setPadding((int) (12 * d), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.setLayoutParams(a.wrap());
        return r;
    }

    static void loadFriends(MainActivity a, LinearLayout box) {
        box.addView(a.note("Cargando…"));
        call(a, "GET", "/api/social/friends", null, (ok, err) -> {
            box.removeAllViews();
            if (err != null) { box.addView(a.note(err)); return; }
            JSONArray in = ok.optJSONArray("incoming"), fr = ok.optJSONArray("friends"), out = ok.optJSONArray("outgoing");
            for (int i = 0; in != null && i < in.length(); i++) {
                JSONObject p = in.optJSONObject(i);
                View row = personRow(a, p, "· quiere ser tu amigo");
                row.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle(p.optString("name") + " quiere ser tu amigo")
                        .setPositiveButton("Aceptar", (dl, w) -> answer(a, p.optString("name"), true))
                        .setNegativeButton("Rechazar", (dl, w) -> answer(a, p.optString("name"), false)).show());
                ((GradientDrawable) row.getBackground()).setStroke((int) (2 * a.d), GOLD);
                box.addView(row);
            }
            int n = fr != null ? fr.length() : 0;
            for (int i = 0; i < n; i++) {
                JSONObject p = fr.optJSONObject(i);
                View row = personRow(a, p, null);
                row.setOnClickListener(v -> showUser(a, p.optString("name")));
                box.addView(row);
            }
            for (int i = 0; out != null && i < out.length(); i++) box.addView(a.note("⏳ Esperando a que " + out.optJSONObject(i).optString("name") + " acepte"));
            if (n == 0 && (in == null || in.length() == 0)) box.addView(a.note("Aún no tienes amigos. Añádelos por su nombre de cuenta."));
            max(a, "friends", n);
            checkAchievements(a);
        });
    }

    static void answer(MainActivity a, String name, boolean yes) {
        try {
            call(a, "POST", "/api/social/friend/answer", new JSONObject().put("name", name).put("accept", yes), (ok, err) -> refreshPage(a));
        } catch (Exception ignored) { }
    }

    static void addFriend(MainActivity a) {
        EditText in = new EditText(a);
        in.setHint("Nombre de su cuenta");
        in.setSingleLine();
        new AlertDialog.Builder(a).setTitle("Añadir amigo").setView(in)
                .setPositiveButton("Enviar solicitud", (dl, w) -> {
                    try {
                        call(a, "POST", "/api/social/friend/add", new JSONObject().put("name", in.getText().toString().trim()), (ok, err) -> {
                            a.select(5);
                            toast(a, err != null ? err : ok.optBoolean("accepted") ? "¡Ya sois amigos!" : "Solicitud enviada", err == null);
                            if (err == null) refreshPage(a);
                        });
                    } catch (Exception ignored) { }
                }).setNegativeButton("Cancelar", null).show();
    }

    static void toast(MainActivity a, String msg, boolean good) {
        if (good) Sfx.ok(a); else Sfx.error(a);
        android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    static void showUser(MainActivity a, String name) {
        if (name.equalsIgnoreCase(Cloud.name(a))) { showProfile(a); return; }
        call(a, "GET", "/api/social/user?name=" + android.net.Uri.encode(name), null, (ok, err) -> {
            if (err != null) { toast(a, err, false); return; }
            showCard(a, ok, false);
        });
    }

    static void chooseTitle(MainActivity a) {
        List<String> ids = unlockedIds(a, a.game);
        List<String> titles = new ArrayList<>();
        titles.add("(sin título)");
        for (String[] x : ACH) if (ids.contains(x[0])) titles.add(x[3]);
        new AlertDialog.Builder(a).setTitle("Elige tu título").setItems(titles.toArray(new String[0]), (dl, w) -> {
            JSONObject s = st(a);
            try { s.put("title", w == 0 ? "" : titles.get(w)); } catch (Exception ignored) { }
            save(a, s);
            sendProfile(a);
            refreshPage(a);
        }).show();
    }

    static void showAchievements(MainActivity a) {
        JSONObject s = st(a);
        int lib = libGot(a);
        StringBuilder b = new StringBuilder();
        for (String[] x : ACH) {
            boolean on = unlocked(a, a.game, x[0], s, lib);
            b.append(on ? "🏆 " : "🔒 ").append(x[1]).append("\n     ").append(x[2]).append(on ? "\n     Título: «" + x[3] + "»" : "").append("\n\n");
        }
        new AlertDialog.Builder(a).setTitle("Logros").setMessage(b.toString().trim()).setPositiveButton("Cerrar", null).show();
    }

    static void showTop(MainActivity a) {
        call(a, "GET", "/api/social/top", null, (ok, err) -> {
            if (err != null) { toast(a, err, false); return; }
            ScrollView sv = new ScrollView(a);
            LinearLayout l = a.column();
            l.setBackground(a.round(BG, 26));
            l.addView(a.title("🌍 Top mundial"));
            if (!ok.isNull("me")) l.addView(a.note("Tu puesto: " + ok.optInt("me")));
            JSONArray top = ok.optJSONArray("top");
            for (int i = 0; top != null && i < top.length(); i++) {
                JSONObject p = top.optJSONObject(i);
                String medal = i == 0 ? "🥇" : i == 1 ? "🥈" : i == 2 ? "🥉" : "#" + (i + 1);
                View row = personRow(a, p, "· " + p.optInt("points") + " pts");
                ((TextView) ((LinearLayout) row).getChildAt(1)).setText(medal + " " + ((TextView) ((LinearLayout) row).getChildAt(1)).getText());
                if (p.optString("name").equalsIgnoreCase(Cloud.name(a))) ((GradientDrawable) row.getBackground()).setStroke((int) (2 * a.d), ACCENT);
                row.setOnClickListener(v -> showUser(a, p.optString("name")));
                l.addView(row);
            }
            l.addView(a.button("Cerrar", Theme.BTN, v -> a.closeOverlay()));
            sv.addView(l);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.setMargins((int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d));
            a.openOverlay(sv, lp, true);
        });
    }

    // =============================================================== foto de perfil
    private static final Map<String, Bitmap> avatars = new HashMap<>();
    private static final java.util.Set<String> noAvatar = new java.util.HashSet<>();

    static Bitmap decode64(String b64) {
        try { byte[] raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT); return android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length); }
        catch (Exception e) { return null; }
    }

    static Bitmap myAvatar(Context c) {
        String b64 = Game.prefs(c).getString("avatar", null);
        if (b64 == null) return null;
        Bitmap b = avatars.get("\u0000me");
        if (b == null) { b = decode64(b64); if (b != null) avatars.put("\u0000me", b); }
        return b;
    }

    static void round(ImageView iv) {
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(Theme.DARK);
        iv.setBackground(o);
        iv.setClipToOutline(true);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
    }

    /** Pone la foto de esa persona en el ImageView si tiene (se pide una vez y se guarda en memoria). */
    static void loadAvatar(MainActivity a, String name, ImageView iv) {
        if (name.equalsIgnoreCase(Cloud.name(a))) { Bitmap m = myAvatar(a); if (m != null) { round(iv); iv.setImageBitmap(m); } return; }
        Bitmap c = avatars.get(name.toLowerCase());
        if (c != null) { round(iv); iv.setImageBitmap(c); return; }
        if (noAvatar.contains(name.toLowerCase())) return;
        call(a, "GET", "/api/social/avatar?name=" + android.net.Uri.encode(name), null, (ok, err) -> {
            String img = ok != null && !ok.isNull("img") ? ok.optString("img") : null;
            Bitmap b = img != null ? decode64(img) : null;
            if (b == null) { noAvatar.add(name.toLowerCase()); return; }
            avatars.put(name.toLowerCase(), b);
            round(iv);
            iv.setImageBitmap(b);
        });
    }

    /** Al tocar tu foto: elegir un Digimon que hayas visto o una foto tuya. */
    static void chooseAvatar(MainActivity a) { pickDigiAvatar(a); }

    static void pickDigiAvatar(MainActivity a) {
        float d = a.d;
        java.util.Set<Integer> ids = new java.util.TreeSet<>(a.gotSet());
        ids.addAll(a.seenSet());
        if (a.game.hasPet()) ids.add(a.game.id);
        ScrollView sv = new ScrollView(a);
        LinearLayout l = a.column();
        l.setBackground(a.round(BG, 26));
        l.addView(a.title("Foto de perfil"));
        l.addView(a.note("Elige uno de los Digimon que has conseguido o visto en combate (" + ids.size() + "), o usa una foto tuya abajo."));
        android.widget.GridLayout grid = new android.widget.GridLayout(a);
        grid.setColumnCount(5);
        int cell = (int) ((a.getResources().getDisplayMetrics().widthPixels - 80 * d) / 5);
        for (int id : ids) {
            Bitmap sp = Data.icon(a, id);
            if (sp == null) continue;
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(Data.crisp(a, sp));
            iv.setBackground(a.round(CARD, 12));
            iv.setPadding((int) (6 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));
            iv.setOnClickListener(v -> {
                // el sprite ampliado sin suavizar, centrado sobre fondo oscuro
                Bitmap out = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(out);
                c.drawColor(Theme.CARD);
                int[] vis = Data.visibleRows(sp);
                float visH = vis[1] - vis[0] + 1, sc = Math.min(130f / visH, 140f / sp.getWidth());
                Paint px = new Paint(); px.setFilterBitmap(false);
                float bw = sp.getWidth() * sc, top = 80 - visH * sc / 2 - vis[0] * sc;
                Data.draw(c, sp, new RectF(80 - bw / 2, top, 80 + bw / 2, top + sp.getHeight() * sc), px);
                a.closeOverlay();
                setAvatarBitmap(a, out, Bitmap.CompressFormat.PNG);
            });
            android.widget.GridLayout.LayoutParams gp = new android.widget.GridLayout.LayoutParams();
            gp.width = cell; gp.height = cell;
            gp.setMargins((int) (3 * d), (int) (3 * d), (int) (3 * d), (int) (3 * d));
            grid.addView(iv, gp);
        }
        l.addView(grid);
        // opcion personalizada resaltada: una foto tuya
        LinearLayout custom = new LinearLayout(a);
        custom.setGravity(Gravity.CENTER_VERTICAL);
        custom.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        GradientDrawable cb = a.round(0xFF1A3A2A, 18);
        cb.setStroke((int) (3 * d), ACCENT);
        custom.setBackground(cb);
        TextView cam = new TextView(a);
        cam.setText("📷");
        cam.setTextSize(30);
        custom.addView(cam);
        TextView ct = new TextView(a);
        ct.setText("Personalizado\nUna foto tuya de la galería (la recortas tú)");
        ct.setTextColor(Theme.TEXT); ct.setTextSize(15); ct.setTypeface(Theme.font());
        ct.setPadding((int) (14 * d), 0, 0, 0);
        custom.addView(ct);
        LinearLayout.LayoutParams clp = a.wrap();
        clp.setMargins(0, (int) (14 * d), 0, (int) (6 * d));
        custom.setLayoutParams(clp);
        custom.setOnClickListener(v -> { Sfx.tap(a); a.closeOverlay(); a.pickAvatar(); });
        l.addView(custom);
        l.addView(a.button("Cancelar", Theme.BTN, v -> { a.closeOverlay(); showProfile(a); }));
        sv.addView(l);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (12 * d));
        a.openOverlay(sv, lp, true);
    }

    static void setAvatarBitmap(MainActivity a, Bitmap small, Bitmap.CompressFormat fmt) {
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            small.compress(fmt, 82, bo);
            String b64 = android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
            Game.prefs(a).edit().putString("avatar", b64).apply();
            avatars.remove("\u0000me");
            a.refreshAvatar();
            call(a, "POST", "/api/social/avatar", new JSONObject().put("img", b64), (ok, err) -> toast(a, err != null ? err : "¡Foto de perfil guardada!", err == null));
            if (a.overlayBusy) a.closeOverlay();
            showProfile(a);
        } catch (Exception e) { toast(a, "No he podido guardar la foto", false); }
    }

    /** Abre la foto elegida en un recortador: la mueves y la acercas dentro del cuadro, y se guarda lo que queda dentro. */
    static void setAvatar(MainActivity a, android.net.Uri uri) {
        Bitmap src;
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            java.io.InputStream in = a.getContentResolver().openInputStream(uri);
            android.graphics.BitmapFactory.decodeStream(in, null, o); in.close();
            int sample = 1; while (Math.max(o.outWidth, o.outHeight) / sample > 1400) sample *= 2;
            o = new android.graphics.BitmapFactory.Options(); o.inSampleSize = sample;
            in = a.getContentResolver().openInputStream(uri);
            src = android.graphics.BitmapFactory.decodeStream(in, null, o); in.close();
            if (src == null) throw new Exception();
        } catch (Exception e) { toast(a, "No he podido abrir esa foto", false); return; }
        final Bitmap img = src;
        float d = a.d;
        // estado: escala de la foto y desplazamiento de su centro respecto al centro del cuadro
        final float[] st = {0, 0, 0};
        class CropView extends View {
            CropView() { super(a); }
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float lastX, lastY;
            final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(a, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(android.view.ScaleGestureDetector det) { st[0] = Math.max(minScale(), Math.min(minScale() * 6, st[0] * det.getScaleFactor())); clamp(); invalidate(); return true; }
            });
            float side() { return Math.min(getWidth(), getHeight()) * 0.82f; }
            float minScale() { return side() / Math.min(img.getWidth(), img.getHeight()); }
            void clamp() {
                float hw = img.getWidth() * st[0] / 2 - side() / 2, hh = img.getHeight() * st[0] / 2 - side() / 2;
                st[1] = Math.max(-hw, Math.min(hw, st[1])); st[2] = Math.max(-hh, Math.min(hh, st[2]));
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                pinch.onTouchEvent(e);
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1 && !pinch.isInProgress()) {
                    st[1] += e.getX() - lastX; st[2] += e.getY() - lastY; lastX = e.getX(); lastY = e.getY(); clamp(); invalidate();
                } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) { lastX = e.getX(0); lastY = e.getY(0); }
                return true;
            }
            @Override protected void onDraw(Canvas c) {
                if (st[0] == 0) st[0] = minScale();
                float w = getWidth(), h = getHeight(), cx = w / 2 + st[1], cy = h / 2 + st[2];
                float iw = img.getWidth() * st[0], ih = img.getHeight() * st[0];
                c.drawColor(0xFF0B1020);
                Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
                Data.draw(c, img, new RectF(cx - iw / 2, cy - ih / 2, cx + iw / 2, cy + ih / 2), bp);
                // oscurece lo de fuera y marca el circulo de la foto de perfil
                float sd = side(), l = (w - sd) / 2, t = (h - sd) / 2;
                android.graphics.Path hole = new android.graphics.Path();
                hole.setFillType(android.graphics.Path.FillType.EVEN_ODD);
                hole.addRect(0, 0, w, h, android.graphics.Path.Direction.CW);
                hole.addCircle(w / 2, h / 2, sd / 2, android.graphics.Path.Direction.CW);
                p.setStyle(Paint.Style.FILL); p.setColor(0xAA000000);
                c.drawPath(hole, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(0xFF7FE3B0);
                c.drawCircle(w / 2, h / 2, sd / 2, p);
                p.setStrokeWidth(1 * d); p.setColor(0x66FFFFFF);
                c.drawRect(l, t, l + sd, t + sd, p);
            }
            Bitmap result() {
                float w = getWidth(), h = getHeight(), sd = side();
                float cx = w / 2 + st[1], cy = h / 2 + st[2];
                float left = ((w - sd) / 2 - (cx - img.getWidth() * st[0] / 2)) / st[0], top = ((h - sd) / 2 - (cy - img.getHeight() * st[0] / 2)) / st[0];
                int s0 = Math.max(1, Math.round(sd / st[0]));
                int x0 = Math.max(0, Math.min(img.getWidth() - s0, Math.round(left))), y0 = Math.max(0, Math.min(img.getHeight() - s0, Math.round(top)));
                s0 = Math.min(s0, Math.min(img.getWidth(), img.getHeight()));
                return Bitmap.createScaledBitmap(Bitmap.createBitmap(img, x0, y0, s0, s0), 160, 160, true);
            }
        }
        CropView crop = new CropView();
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B1020);
        root.setPadding((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (12 * d));
        root.addView(a.title("Recorta tu foto"));
        root.addView(a.note("Arrastra para mover la foto y pellizca para acercarla. Lo que quede dentro del círculo será tu foto."));
        root.addView(crop, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout row = new LinearLayout(a);
        row.addView(a.button("Cancelar", Theme.BTN, v -> { a.closeOverlay(); showProfile(a); }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(a.button("✓ Usar esta foto", 0xFF2E8A5B, v -> {
            try {
                Bitmap out = crop.result();
                a.closeOverlay();
                setAvatarBitmap(a, out, Bitmap.CompressFormat.JPEG);
            } catch (Exception e) { toast(a, "No he podido recortarla", false); }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);
        if (a.overlayBusy) a.closeOverlay();
        a.openOverlay(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
    }

    // =============================================================== perfil con barras
    static View bar(MainActivity a, String label, String value, float frac, int color) {
        float d = a.d;
        View v = new View(a) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                p.setTypeface(Theme.font());
                p.setTextSize(13 * d); p.setColor(Color.WHITE); p.setTextAlign(Paint.Align.LEFT);
                c.drawText(label, 2 * d, 15 * d, p);
                p.setTextAlign(Paint.Align.RIGHT); p.setColor(color);
                c.drawText(value, w - 2 * d, 15 * d, p);
                RectF r = new RectF(0, 22 * d, w, h - 2 * d);
                p.setColor(0xFF2A3550);
                c.drawRoundRect(r, 8 * d, 8 * d, p);
                float f = Math.max(0, Math.min(1, frac));
                if (f > 0) {
                    p.setColor(color);
                    c.drawRoundRect(new RectF(0, r.top, Math.max(r.height(), w * f), r.bottom), 8 * d, 8 * d, p);
                    p.setColor(0x44FFFFFF);
                    c.drawRoundRect(new RectF(4 * d, r.top + 2 * d, Math.max(r.height(), w * f) - 4 * d, r.top + r.height() * 0.4f), 4 * d, 4 * d, p);
                }
            }
        };
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (42 * d));
        lp.setMargins(0, (int) (6 * d), 0, (int) (6 * d));
        v.setLayoutParams(lp);
        return v;
    }

    /** Tu perfil: los mismos datos que ven tus amigos, en la misma tarjeta. */
    static void showProfile(MainActivity a) {
        Game g = a.game;
        JSONObject s = st(a);
        JSONObject p = new JSONObject();
        try {
            p.put("name", Cloud.name(a)).put("title", s.optString("title", "")).put("level", accountLevel(a, g))
                    .put("points", s.optInt("arcPoints", 0)).put("wins", s.optInt("arcWins", 0))
                    .put("digi", g.hasPet() && g.dead == 0 ? g.id : JSONObject.NULL).put("digiLevel", g.level)
                    .put("achN", unlockedIds(a, g).size())
                    .put("stats", myStats(a));
        } catch (Exception ignored) { }
        showCard(a, p, true);
    }

    /** Datos extra que se suben con el perfil para que tus amigos vean tu tarjeta completa. */
    static JSONObject myStats(MainActivity a) {
        JSONObject s = st(a), o = new JSONObject();
        try { o.put("best", s.optInt("arcBest", 0)).put("total", s.optInt("wins", 0)).put("lib", libGot(a)).put("coins", s.optInt("coins", 0)); } catch (Exception ignored) { }
        return o;
    }

    /**
     * Tarjeta de perfil con identidad pixel art: foto en marco del color de su rango, nombre, titulo, rango, su Digimon
     * y barras por bloques en dos columnas. Es la misma para ti y para tus amigos.
     */
    static void showCard(MainActivity a, JSONObject p, boolean mine) {
        float d = a.d;
        String name = p.optString("name");
        int pts = p.optInt("points", 0), ri = rankIndex(pts), rc = RANK_COLOR[ri];
        JSONObject st = p.optJSONObject("stats");
        if (st == null) st = new JSONObject();
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * d);
        card.setPadding(pad, pad, pad, (int) (12 * d));
        card.setBackground(a.round(Theme.CARD, 20));

        // ---- cabecera: foto | nombre, titulo, rango | Digimon
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout pic = new FrameLayout(a);
        Theme.Box ring = new Theme.Box(Theme.DARK, d, false);
        ring.setStroke(1, rc);
        pic.setBackground(ring);
        int ps = (int) (6 * d);
        pic.setPadding(ps, ps, ps, ps);
        ImageView av = new ImageView(a);
        av.setScaleType(ImageView.ScaleType.CENTER_CROP);
        boolean hasDigi = !p.isNull("digi") && p.has("digi");
        int digi = hasDigi ? p.optInt("digi") : -1;
        Bitmap ownPic = mine ? myAvatar(a) : null;
        if (ownPic != null) av.setImageBitmap(ownPic);
        else if (digi >= 0) { Bitmap sp = Data.icon(a, digi); if (sp != null) av.setImageDrawable(Data.crisp(a, sp)); }
        if (!mine) loadAvatar(a, name, av);
        if (mine) av.setOnClickListener(v -> { a.closeOverlay(); chooseAvatar(a); });
        pic.addView(av, new FrameLayout.LayoutParams((int) (64 * d), (int) (64 * d)));
        head.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout who = new LinearLayout(a);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setPadding((int) (12 * d), 0, (int) (6 * d), 0);
        TextView nm = new TextView(a);
        nm.setText(name); nm.setTextColor(Theme.TEXT); nm.setTextSize(19); nm.setTypeface(Theme.font());
        nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        who.addView(nm);
        String title = p.optString("title", "");
        boolean noTitle = title.isEmpty() || "null".equals(title);
        TextView tt = new TextView(a);
        tt.setText(noTitle ? "Sin título" : "«" + title + "»");
        tt.setTextColor(noTitle ? TEXT2 : GOLD); tt.setTextSize(12);
        who.addView(tt);
        TextView rk = new TextView(a);
        rk.setText(" 🏅 " + RANK[ri] + " ");
        rk.setTextColor(rc); rk.setTextSize(13); rk.setTypeface(Theme.font());
        Theme.Box chip = new Theme.Box(Theme.mix(Theme.DARK, rc, 0.18f), d, false);
        chip.setStroke(1, rc);
        rk.setBackground(chip);
        rk.setPadding((int) (8 * d), (int) (3 * d), (int) (8 * d), (int) (3 * d));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = (int) (4 * d);
        who.addView(rk, rlp);
        head.addView(who, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (digi >= 0) {                                   // su Digimon, animado
            final int dg = digi;
            View mon = new View(a) {
                final Paint px = new Paint();
                final long t0 = android.os.SystemClock.uptimeMillis();
                @Override protected void onDraw(Canvas c) {
                    Bitmap b = Data.frame(getContext(), dg, "idle", android.os.SystemClock.uptimeMillis() - t0);
                    if (b == null) return;
                    Data.Placed pl = Data.place(getContext(), dg, b, getWidth() / 2f, getHeight() - 14 * d, getHeight() * 0.62f);
                    c.save();
                    if (Data.facesRight(dg)) c.scale(-1, 1, getWidth() / 2f, 0);
                    Data.draw(c, b, pl.dst, px);
                    c.restore();
                    Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
                    t.setColor(Theme.TEXT2); t.setTextSize(10 * d); t.setTextAlign(Paint.Align.CENTER); t.setTypeface(Theme.font());
                    c.drawText("Nv " + p.optInt("digiLevel", 1), getWidth() / 2f, getHeight() - 2 * d, t);
                    postInvalidateDelayed(60);
                }
            };
            head.addView(mon, new LinearLayout.LayoutParams((int) (64 * d), (int) (78 * d)));
        }
        card.addView(head);

        // ---- barras en dos columnas
        int lvl = p.optInt("level", 0), lvlGoal = lvl < 50 ? 50 : lvl < 200 ? 200 : lvl < 500 ? 500 : ((lvl / 500) + 1) * 500;
        int lo = RANK_AT[ri], hi = ri + 1 < RANK_AT.length ? RANK_AT[ri + 1] : lo;
        int arcW = p.optInt("wins", 0), best = st.optInt("best", 0), total = st.optInt("total", -1), lib = st.optInt("lib", -1);
        int achN = p.has("achN") ? p.optInt("achN") : p.optJSONArray("achievements") != null ? p.optJSONArray("achievements").length() : 0;
        List<Object[]> bars = new ArrayList<>();
        bars.add(new Object[]{"⭐ Nivel", lvl + "/" + lvlGoal, lvl / (float) lvlGoal, 0xFFFFC93C});
        bars.add(new Object[]{"🏅 Rango", hi > lo ? pts + "/" + hi : pts + " máx", hi > lo ? (pts - lo) / (float) (hi - lo) : 1f, rc});
        bars.add(new Object[]{"🕹 Racha", best + "/30", best / 30f, 0xFFFF8A2B});
        bars.add(new Object[]{"⚔ Arcade", String.valueOf(arcW), Math.min(1f, arcW / 100f), 0xFFFF5A5F});
        if (total >= 0) { int wg = total < 10 ? 10 : total < 100 ? 100 : ((total / 100) + 1) * 100; bars.add(new Object[]{"🥊 Victorias", total + "/" + wg, total / (float) wg, 0xFFEF5350}); }
        bars.add(new Object[]{"🏆 Logros", achN + "/" + ACH.length, achN / (float) ACH.length, 0xFFAB47BC});
        if (lib >= 0) bars.add(new Object[]{"📖 Library", lib + "/" + Data.digis.size(), lib / (float) Math.max(1, Data.digis.size()), 0xFF42A5F5});
        if (mine) { int coins = st.optInt("coins", 0); bars.add(new Object[]{"🪙 Monedas", String.valueOf(coins), Math.min(1f, coins / 200f), 0xFFFFE066}); }
        GridLayout grid = new GridLayout(a);
        grid.setColumnCount(2);
        grid.setPadding(0, (int) (10 * d), 0, (int) (4 * d));
        for (Object[] bv : bars) {
            View cell = new View(a) {
                final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c) {
                    float w = getWidth();
                    t.setTypeface(Theme.font()); t.setTextSize(11 * d);
                    t.setColor(Theme.TEXT); t.setTextAlign(Paint.Align.LEFT);
                    c.drawText((String) bv[0], 0, 12 * d, t);
                    t.setColor((int) bv[3]); t.setTextAlign(Paint.Align.RIGHT);
                    c.drawText((String) bv[1], w, 12 * d, t);
                    Theme.pixelBar(c, new RectF(0, 16 * d, w, 28 * d), (float) bv[2], (int) bv[3], d);
                }
            };
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            glp.width = 0; glp.height = (int) (32 * d);
            glp.setMargins((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
            grid.addView(cell, glp);
        }
        card.addView(grid);

        // ---- botones
        LinearLayout row = new LinearLayout(a);
        if (mine) {
            row.addView(a.button("🏷 Título", Theme.BTN, v -> { a.closeOverlay(); chooseTitle(a); }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(a.button("🏆 Logros", Theme.BTN, v -> showAchievements(a)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        row.addView(a.button("Cerrar", Theme.BTN, v -> a.closeOverlay()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(row);
        if (mine) { TextView ch = a.note("Toca tu foto para cambiarla"); ch.setGravity(Gravity.CENTER); card.addView(ch); }

        int maxW = (int) Math.min(a.getResources().getDisplayMetrics().widthPixels - 28 * d, 400 * d);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        a.openOverlay(card, lp, true);
        card.setScaleX(0.92f); card.setScaleY(0.92f);
        card.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
    }

    // =============================================================== retos: aviso desplegable arriba
    private static boolean polling;
    private static View banner;

    static void pollChallenges(MainActivity a) {
        if (polling || !Cloud.on(a) || banner != null) return;
        polling = true;
        long since = Game.prefs(a).getLong("lastChallenge", 0);
        call(a, "GET", "/api/social/challenges?since=" + since, null, (ok, err) -> {
            polling = false;
            JSONArray ch = ok != null ? ok.optJSONArray("challenges") : null;
            if (ch == null || ch.length() == 0) return;
            long max = since;
            for (int i = 0; i < ch.length(); i++) max = Math.max(max, ch.optJSONObject(i).optLong("id"));
            Game.prefs(a).edit().putLong("lastChallenge", max).apply();
            JSONObject c = ch.optJSONObject(ch.length() - 1);
            showChallenge(a, c.optString("from"), c.optString("code"));
        });
    }

    /** Mira si hay mensajes nuevos en tus guilds (de otros) para que el icono del guild brille. */
    static void pollGuildUnread(MainActivity a) {
        if (!Cloud.on(a)) return;
        call(a, "GET", "/api/social/groups", null, (ok, err) -> {
            JSONArray gs = ok != null ? ok.optJSONArray("groups") : null;
            int unread = 0;
            for (int i = 0; gs != null && i < gs.length(); i++) {
                JSONObject g = gs.optJSONObject(i);
                int gid = g.optInt("id");
                long last = g.optLong("last", 0), seen = Game.prefs(a).getLong("gseen_" + gid, 0);
                if (gid == openGroupId && guildPage != null && guildPage.isShown()) { markSeen(a, gid, last); continue; }
                if (last > seen) unread++;
            }
            setGuildAlert(a, unread > 0 || banner != null);
            final int groups = unread;
            // solicitudes de amistad pendientes tambien cuentan para el +N
            call(a, "GET", "/api/social/friends", null, (fo, fe) -> {
                JSONArray in = fo != null ? fo.optJSONArray("incoming") : null;
                setSocialCount(a, groups + (in != null ? in.length() : 0) + (banner != null ? 1 : 0));
            });
        });
    }

    static void setSocialCount(MainActivity a, int n) {
        if (Icons.socialCount == n) return;
        Icons.socialCount = n;
        a.invalidateNav();
    }

    static void markSeen(Context c, int gid, long last) {
        if (last > Game.prefs(c).getLong("gseen_" + gid, 0)) Game.prefs(c).edit().putLong("gseen_" + gid, last).apply();
    }

    static void setGuildAlert(MainActivity a, boolean on) {
        if (Icons.guildAlert == on) return;
        Icons.guildAlert = on;
        a.invalidateNav();
    }

    static void showChallenge(MainActivity a, String from, String code) {
        float d = a.d;
        FrameLayout root = (FrameLayout) a.overlay.getParent();
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (12 * d));
        GradientDrawable bg = a.round(0xFF2A1A12, 20);
        bg.setStroke((int) (2 * d), 0xFFFFA726);
        b.setBackground(bg);
        b.setElevation(12 * d);
        TextView t = new TextView(a);
        t.setText("⚔ " + from + " te reta a un combate");
        t.setTextColor(Color.WHITE); t.setTextSize(17); t.setTypeface(Theme.font());
        b.addView(t);
        LinearLayout row = new LinearLayout(a);
        Runnable hide = () -> {
            if (banner == null) return;
            View v = banner; banner = null;
            v.animate().translationY(-v.getHeight() - 40 * d).setDuration(250).withEndAction(() -> root.removeView(v)).start();
        };
        row.addView(a.button("Aceptar", 0xFF2E8A5B, v -> {
            hide.run();
            if (a.overlayBusy) a.closeOverlay();
            a.select(0);
            a.onlineJoinCode(code);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(a.button("Rechazar", 0xFF8A2B2B, v -> {
            hide.run();
            try { Online.call(a.server(), "POST", "/api/room/decline", new JSONObject().put("code", code), (o2, e2) -> { }); } catch (Exception ignored) { }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        b.addView(row);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        lp.setMargins((int) (10 * d), (int) (8 * d), (int) (10 * d), 0);
        root.addView(b, lp);
        banner = b;
        setGuildAlert(a, true);
        b.setTranslationY(-300 * d);
        b.animate().translationY(0).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
        Sfx.fanfare(a);
        try { ((android.os.Vibrator) a.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(300); } catch (Exception ignored) { }
        a.handler.postDelayed(hide, 60000);
    }

    // =============================================================== modo Arcade
    /** Escalera de 30 rivales al azar, de menos a mas fuertes. Si pierdes, vuelves a empezar con otros 30. */
    static void newLadder(Context c) {
        List<Integer> ids = new ArrayList<>();
        for (Data.Digi g : Data.digis) if (g.stage >= 1) ids.add(g.id);
        java.util.Collections.shuffle(ids);
        List<int[]> lad = new ArrayList<>();
        for (int i = 0; i < 30 && i < ids.size(); i++) lad.add(new int[]{ids.get(i), 0});
        // nivel de cada rival segun su puesto y orden por poder
        for (int[] r : lad) r[1] = 1;
        lad.sort((x, y) -> Game.power(x[0], 1) - Game.power(y[0], 1));
        for (int i = 0; i < lad.size(); i++) { int cap = Game.levelCap(lad.get(i)[0]); lad.get(i)[1] = Math.max(1, Math.round((cap - 1) * i / 29f) + 1); }
        JSONObject s = st(c);
        try {
            JSONArray a = new JSONArray();
            for (int[] r : lad) a.put(new JSONArray().put(r[0]).put(r[1]));
            s.put("arcLadder", a);
            s.put("arcStep", 0);
        } catch (Exception ignored) { }
        save(c, s);
    }

    static void showArcade(MainActivity a) {
        Game g = a.game;
        if (!g.hasPet() || g.dead != 0) { a.say("Primero elige un huevo", false); return; }
        if (g.stage() == 0) { a.say("Es muy pequeño para el Arcade", false); return; }
        JSONObject s = st(a);
        if (s.optJSONArray("arcLadder") == null) { newLadder(a); s = st(a); }
        JSONArray lad = s.optJSONArray("arcLadder");
        int step = s.optInt("arcStep", 0);
        JSONArray cur = lad.optJSONArray(Math.min(step, lad.length() - 1));
        int enemy = cur.optInt(0), level = cur.optInt(1);
        ScrollView sv = new ScrollView(a);
        LinearLayout l = a.column();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setBackground(a.round(CARD, 26));
        l.addView(a.title("🕹 Arcade"));
        TextView prog = a.note("Rival " + (step + 1) + " de 30  ·  " + rankName(s.optInt("arcPoints", 0)) + " (" + s.optInt("arcPoints", 0) + " pts)\nSi pierdes, vuelves a empezar con otros 30 rivales.");
        prog.setGravity(Gravity.CENTER);
        l.addView(prog);
        // barra de progreso de 30 casillas
        View bar = new View(a) {
            @Override protected void onDraw(Canvas c) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                float w = getWidth() / 30f;
                for (int i = 0; i < 30; i++) {
                    p.setColor(i < step ? ACCENT : i == step ? GOLD : 0xFF2A3550);
                    c.drawRoundRect(new RectF(i * w + 1, 0, (i + 1) * w - 1, getHeight()), 4, 4, p);
                }
            }
        };
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (14 * a.d));
        bl.setMargins(0, (int) (6 * a.d), 0, (int) (10 * a.d));
        l.addView(bar, bl);
        ImageView iv = new ImageView(a);
        Bitmap b = Data.icon(a, enemy);
        if (b != null) iv.setImageDrawable(Data.crisp(a, b));
        l.addView(iv, new LinearLayout.LayoutParams((int) (110 * a.d), (int) (110 * a.d)));
        int chance = Game.winChance(g.id, g.strength, g.level, g.training, g.sick != 0, enemy, 2, level, 0);
        TextView who = a.note(Data.name(enemy) + "  ·  Nv " + level + "  ·  ⚡" + Game.power(enemy, level)
                + "\nTu " + Data.name(g.id) + ": ⚡" + g.power() + "  ·  " + chance + "% de ganar");
        who.setGravity(Gravity.CENTER);
        who.setTextColor(Theme.TEXT);
        l.addView(who);
        l.addView(a.button("⚔ ¡Pelear!", 0xFFB5751B, v -> arcadeFight(a, enemy, level, step)));
        l.addView(a.button("Salir", Theme.BTN, v -> a.closeOverlay()));
        l.addView(a.note("Puntos por victoria: 10 + 3 por cada rival que llevas. Completar los 30: +200.\nEl Arcade no cansa ni enferma a tu Digimon, pero sí gana exp y monedas."));
        sv.addView(l);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.setMargins((int) (14 * a.d), 0, (int) (14 * a.d), 0);
        a.openOverlay(sv, lp, true);
    }

    static void arcadeFight(MainActivity a, int enemy, int level, int step) {
        Game g = a.game;
        if (g.isAsleep()) { a.closeOverlay(); a.say("Está durmiendo", false); return; }
        a.markSeen(enemy);
        int chance = Game.winChance(g.id, g.strength, g.level, g.training, g.sick != 0, enemy, 2, level, 0);
        boolean win = rnd.nextInt(100) < chance;
        int ep = Game.power(enemy, level);
        g.gainXp(win ? ep * 3 / 10 : Math.max(1, ep / 30));
        int coins = battleCoins(a, g, enemy, win);
        JSONObject s = st(a);
        String r1, r2;
        try {
            if (win) {
                int pts = 10 + 3 * step;
                s.put("arcPoints", s.optInt("arcPoints", 0) + pts);
                s.put("arcWins", s.optInt("arcWins", 0) + 1);
                s.put("arcBest", Math.max(s.optInt("arcBest", 0), step + 1));
                s.put("wins", s.optInt("wins", 0) + 1);
                if (step + 1 >= 30) {
                    s.put("arcPoints", s.optInt("arcPoints", 0) + 200);
                    s.put("arcClears", s.optInt("arcClears", 0) + 1);
                    r1 = "¡ARCADE COMPLETADO! +" + (pts + 200) + " pts";
                    s.remove("arcLadder");
                } else { s.put("arcStep", step + 1); r1 = "+" + pts + " pts  ·  rival " + (step + 2) + "/30"; }
            } else { r1 = "Vuelves a empezar…"; s.remove("arcLadder"); }
            r2 = "+" + coins + " 🪙  ·  " + rankName(s.optInt("arcPoints", 0));
        } catch (Exception e) { r1 = ""; r2 = ""; }
        save(a, s);
        g.save(a);
        Bitmap bg = Data.battleBg(a, rnd.nextInt(Math.max(1, Data.battleBgCount(a))));
        BattleView bv = new BattleView(a, g.id, enemy, win, bg, "🕹 Arcade " + (step + 1) + "/30");
        bv.setLevels(g.level, level);
        bv.setResultText(r1, r2);
        a.openOverlay(bv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
        bv.setListener(() -> { a.closeOverlay(); checkAchievements(a); if (win) showArcade(a); else { a.refresh(); refreshPage(a); } });
    }

    // =============================================================== grupos
    // =============================================================== pestana Guild
    static FrameLayout guildPage;

    static View buildGuildPage(MainActivity a) {
        guildPage = new FrameLayout(a);
        return guildPage;
    }

    /** Si estas en un guild sale directamente (con selector si estas en varios); si no, te propone unirte o crear uno. */
    static void refreshGuild(MainActivity a) {
        guildPage.removeAllViews();
        closeGroup(a);
        TextView wait = a.note("Cargando tu guild…");
        wait.setPadding((int) (20 * a.d), (int) (20 * a.d), 0, 0);
        guildPage.addView(wait);
        call(a, "GET", "/api/social/groups", null, (ok, err) -> {
            guildPage.removeAllViews();
            JSONArray gs = ok != null ? ok.optJSONArray("groups") : null;
            if (err != null || gs == null || gs.length() == 0) {
                ScrollView sv = new ScrollView(a);
                LinearLayout l = a.column();
                l.setGravity(Gravity.CENTER_HORIZONTAL);
                l.addView(a.title("Guild"));
                TextView big = new TextView(a);
                big.setText("🛡");
                big.setTextSize(64);
                big.setGravity(Gravity.CENTER);
                l.addView(big);
                TextView n = a.note(err != null ? err : "No estás en ningún guild.\nÚnete a uno con su nombre o crea el tuyo y mete a tus amigos.");
                n.setGravity(Gravity.CENTER);
                l.addView(n);
                l.addView(a.button("🙋 Unirme a un guild", 0xFF2E8A5B, v -> joinGuild(a)));
                l.addView(a.button("🛡 Crear guild (200 🪙)", 0xFF2E5B8A, v -> createGroup(a)));
                l.addView(a.note("Tienes " + coins(a) + " monedas. Cada combate da de 10 a 20 si ganas y 5 si pierdes."));
                sv.addView(l);
                guildPage.addView(sv);
                return;
            }
            int sel = Game.prefs(a).getInt("guildSel", -1), gid = gs.optJSONObject(0).optInt("id");
            for (int i = 0; i < gs.length(); i++) if (gs.optJSONObject(i).optInt("id") == sel) gid = sel;
            guildPage.addView(groupView(a, gid, gs));
        });
    }

    static void joinGuild(MainActivity a) {
        EditText in = new EditText(a);
        in.setHint("Nombre del guild");
        in.setSingleLine();
        new AlertDialog.Builder(a).setTitle("Unirme a un guild").setMessage("Los miembros del guild recibirán tu solicitud y la tienen que aceptar.").setView(in)
                .setPositiveButton("Pedir entrar", (dl, w) -> {
                    try {
                        call(a, "POST", "/api/social/group/request", new JSONObject().put("name", in.getText().toString().trim()),
                                (ok, err) -> toast(a, err != null ? err : "Solicitud enviada: espera a que te acepten", err == null));
                    } catch (Exception ignored) { }
                }).setNegativeButton("Cancelar", null).show();
    }

    static void createGroup(MainActivity a) {
        if (coins(a) < 200) { toast(a, "Necesitas 200 monedas (tienes " + coins(a) + "). ¡A pelear!", false); return; }
        EditText in = new EditText(a);
        in.setHint("Nombre del guild");
        in.setSingleLine();
        new AlertDialog.Builder(a).setTitle("Crear guild (200 🪙)").setView(in)
                .setPositiveButton("Crear", (dl, w) -> {
                    sendProfile(a);           // que el servidor sepa tus monedas
                    a.handler.postDelayed(() -> {
                        try {
                            call(a, "POST", "/api/social/group/create", new JSONObject().put("name", in.getText().toString().trim()), (ok, err) -> {
                                if (err != null) { toast(a, err, false); return; }
                                add(a, "coins", -200);
                                add(a, "groups", 1);
                                checkAchievements(a);
                                toast(a, "¡Guild creado!", true);
                                openGroup(a, ok.optInt("id"));
                            });
                        } catch (Exception ignored) { }
                    }, 800);
                }).setNegativeButton("Cancelar", null).show();
    }

    // ---- pantalla del grupo: mundillo, chat y miembros
    static int openGroupId = -1;
    static JSONArray curMembers;
    static long lastMsg = 0;
    static Runnable poll;

    /** Abre la pestana Guild en ese guild. */
    static void openGroup(MainActivity a, int gid) {
        Game.prefs(a).edit().putInt("guildSel", gid).apply();
        a.select(4);
        refreshGuild(a);
    }

    static View groupView(MainActivity a, int gid, JSONArray myGroups) {
        openGroupId = gid;
        lastMsg = 0;
        float d = a.d;
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding((int) (10 * d), (int) (10 * d), (int) (10 * d), (int) (10 * d));
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = a.title("Grupo");
        head.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (myGroups != null && myGroups.length() > 1) {
            String[] names = new String[myGroups.length()];
            for (int i = 0; i < names.length; i++) names[i] = myGroups.optJSONObject(i).optString("name");
            TextView sw = a.button("⇄", Theme.BTN, v -> new AlertDialog.Builder(a).setTitle("Tus guilds").setItems(names, (dl, w) -> openGroup(a, myGroups.optJSONObject(w).optInt("id"))).show());
            head.addView(sw, new LinearLayout.LayoutParams((int) (56 * d), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        root.addView(head);
        // mundillo
        WorldView world = new WorldView(a);
        GradientDrawable wb = a.round(CARD, 20);
        world.setBackground(wb);
        world.setClipToOutline(true);
        root.addView(world, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (200 * d)));
        // pestanas chat / miembros
        LinearLayout tabs = new LinearLayout(a);
        LinearLayout chat = new LinearLayout(a), members = new LinearLayout(a);
        chat.setOrientation(LinearLayout.VERTICAL); members.setOrientation(LinearLayout.VERTICAL);
        ScrollView chatScroll = new ScrollView(a), memScroll = new ScrollView(a);
        chatScroll.addView(chat); memScroll.addView(members);
        memScroll.setVisibility(View.GONE);
        TextView tChat = a.button("💬 Chat", 0xFF24456B, null), tMem = a.button("🛡 Miembros", Theme.BTN, null);
        tChat.setOnClickListener(v -> { chatScroll.setVisibility(View.VISIBLE); memScroll.setVisibility(View.GONE); tChat.setBackground(a.round(0xFF24456B, 16)); tMem.setBackground(a.round(Theme.BTN, 16)); });
        tMem.setOnClickListener(v -> { chatScroll.setVisibility(View.GONE); memScroll.setVisibility(View.VISIBLE); tMem.setBackground(a.round(0xFF24456B, 16)); tChat.setBackground(a.round(Theme.BTN, 16)); });
        tabs.addView(tChat, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tabs.addView(tMem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(tabs);
        root.addView(chatScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(memScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout send = new LinearLayout(a);
        send.setGravity(Gravity.CENTER_VERTICAL);
        EditText msg = new EditText(a);
        msg.setHint("Escribe al grupo…");
        msg.setTextColor(Theme.TEXT); msg.setHintTextColor(TEXT2); msg.setSingleLine();
        msg.setBackground(a.round(Theme.DARK, 14));
        msg.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        // @: elige a alguien del guild y lo menciona (le llega un aviso al movil)
        TextView at = a.button("@", Theme.BTN, v -> {
            java.util.List<String> names = new java.util.ArrayList<>();
            for (int i = 0; curMembers != null && i < curMembers.length(); i++) {
                String nm = curMembers.optJSONObject(i).optString("name");
                if (!nm.isEmpty() && !nm.equalsIgnoreCase(Cloud.name(a))) names.add(nm);
            }
            if (names.isEmpty()) { toast(a, "No hay nadie más en el guild", false); return; }
            String[] arr = names.toArray(new String[0]);
            new AlertDialog.Builder(a).setTitle("Mencionar a…").setItems(arr, (dl, w) -> {
                String cur = msg.getText().toString();
                String add = (cur.isEmpty() || cur.endsWith(" ") ? "" : " ") + "@" + arr[w] + " ";
                msg.append(add); msg.requestFocus(); msg.setSelection(msg.getText().length());
            }).show();
        });
        send.addView(at, new LinearLayout.LayoutParams((int) (48 * d), ViewGroup.LayoutParams.WRAP_CONTENT));
        send.addView(msg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView sb = a.button("➤", 0xFF2E8A5B, v -> {
            String txt = msg.getText().toString().trim();
            if (txt.isEmpty()) return;
            msg.setText("");
            sendMsg(a, gid, 0, null, txt);
        });
        send.addView(sb, new LinearLayout.LayoutParams((int) (56 * d), ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(send);
        world.onEmote = (to, emo) -> sendMsg(a, gid, 2, to, emo);
        if (poll != null) a.handler.removeCallbacks(poll);
        poll = new Runnable() {
            @Override public void run() {
                if (openGroupId != gid || !root.isAttachedToWindow()) return;
                if (!root.isShown()) { a.handler.postDelayed(this, 3000); return; }      // en otra pestana: no pregunta al servidor
                call(a, "GET", "/api/social/group?id=" + gid + "&since=" + lastMsg, null, (ok, err) -> {
                    if (err != null || openGroupId != gid) return;
                    name.setText("🛡 " + ok.optString("name"));
                    JSONArray mem = ok.optJSONArray("members");
                    curMembers = mem;
                    world.setMembers(mem);
                    fillMembers(a, gid, members, mem, ok.optString("owner"));
                    JSONArray ms = ok.optJSONArray("messages");
                    boolean first = lastMsg == 0;
                    for (int i = 0; ms != null && i < ms.length(); i++) {
                        JSONObject m = ms.optJSONObject(i);
                        lastMsg = Math.max(lastMsg, m.optLong("id"));
                        chat.addView(msgView(a, m));
                        if (m.optInt("kind") == 2 && !first) world.emote(m.optString("from"), m.optString("to"), m.optString("body"));
                    }
                    if (ms != null && ms.length() > 0) chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
                    if (root.isShown()) { markSeen(a, gid, lastMsg); setGuildAlert(a, false); }
                });
                a.handler.postDelayed(this, 3000);
            }
        };
        a.handler.post(poll);
        return root;
    }

    static void closeGroup(MainActivity a) {
        openGroupId = -1;
        if (poll != null) a.handler.removeCallbacks(poll);
    }

    static void sendMsg(MainActivity a, int gid, int kind, String to, String body) {
        try {
            JSONObject b = new JSONObject().put("group", gid).put("kind", kind).put("body", body);
            if (to != null) b.put("to", to);
            call(a, "POST", "/api/social/group/send", b, (ok, err) -> { if (err != null) toast(a, err, false); });
        } catch (Exception ignored) { }
    }

    static View msgView(MainActivity a, JSONObject m) {
        float d = a.d;
        String from = m.optString("from"), to = m.optString("to", ""), body = m.optString("body");
        boolean mine = from.equalsIgnoreCase(Cloud.name(a));
        int kind = m.optInt("kind");
        TextView t = new TextView(a);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (8 * d));
        if (kind == 0) {
            // las @menciones en amarillo; si te mencionan a ti, el mensaje lleva borde
            android.text.SpannableStringBuilder sp = new android.text.SpannableStringBuilder((mine ? "" : from + ": ") + body);
            java.util.regex.Matcher mt = java.util.regex.Pattern.compile("@[A-Za-z0-9_\\-]{3,16}").matcher(sp);
            boolean meMentioned = false;
            String myName = Cloud.name(a);
            while (mt.find()) {
                sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFD54F), mt.start(), mt.end(), android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), mt.start(), mt.end(), android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (myName != null && mt.group().substring(1).equalsIgnoreCase(myName)) meMentioned = true;
            }
            t.setText(sp);
            GradientDrawable mb = a.round(mine ? 0xFF1F5A44 : CARD, 14);
            if (meMentioned && !mine) mb.setStroke((int) (2 * d), 0xFFFFD54F);
            t.setBackground(mb);
            if (!mine) t.setTextColor(Theme.TEXT);
        }
        else if (kind == 2) { t.setText(from + " " + body + " " + to); t.setTextColor(TEXT2); t.setTextSize(12); }
        else if (kind == 3) {
            t.setText("🙋 " + from + " quiere unirse al guild\nToca para aceptarlo");
            GradientDrawable bg = a.round(0xFF1A3A2A, 14);
            bg.setStroke((int) (2 * d), ACCENT);
            t.setBackground(bg);
            final int gid = m.optInt("group", openGroupId);
            t.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("¿Aceptar a " + from + " en el guild?")
                    .setPositiveButton("Aceptar", (dl, w) -> {
                        try { call(a, "POST", "/api/social/group/accept", new JSONObject().put("group", gid).put("name", from), (ok, err) -> toast(a, err != null ? err : from + " ya está en el guild", err == null)); }
                        catch (Exception ignored) { }
                    }).setNegativeButton("No", null).show());
        }
        else {
            boolean forMe = to.equalsIgnoreCase(Cloud.name(a));
            t.setText("⚔ " + from + " reta a " + to + (forMe ? "\nToca para aceptar el combate" : ""));
            GradientDrawable bg = a.round(0xFF4A2A1A, 14);
            bg.setStroke((int) (2 * d), 0xFFFFA726);
            t.setBackground(bg);
            if (forMe) t.setOnClickListener(v -> { a.select(0); a.onlineJoinCode(body); });
        }
        // la hora en pequeñito al final de cada mensaje
        String hh = msgTime(m.optString("at", ""));
        if (!hh.isEmpty()) {
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(t.getText());
            int st = sb.length();
            sb.append("  ").append(hh);
            sb.setSpan(new android.text.style.RelativeSizeSpan(0.7f), st, sb.length(), android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.ForegroundColorSpan((kind == 0 && !mine) || kind == 2 ? Theme.TEXT2 : 0xB3FFFFFF), st, sb.length(), android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setText(sb);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = mine && kind == 0 ? Gravity.END : Gravity.START;
        lp.setMargins(0, (int) (3 * d), 0, (int) (3 * d));
        t.setLayoutParams(lp);
        return t;
    }

    /** "2026-12-23T22:46:01.123" (UTC, del servidor) -> "23:46" en tu hora; si no es de hoy, "22/12 23:46". */
    static String msgTime(String at) {
        if (at == null || at.length() < 16) return "";
        try {
            java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US);
            in.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date dt = in.parse(at.substring(0, 16));
            java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US);
            boolean today = day.format(dt).equals(day.format(new java.util.Date()));
            return new java.text.SimpleDateFormat(today ? "HH:mm" : "dd/MM HH:mm", java.util.Locale.US).format(dt);
        } catch (Exception e) { return ""; }
    }

    static void fillMembers(MainActivity a, int gid, LinearLayout box, JSONArray mem, String owner) {
        box.removeAllViews();
        for (int i = 0; mem != null && i < mem.length(); i++) {
            JSONObject p = mem.optJSONObject(i);
            String n = p.optString("name");
            boolean me = n.equalsIgnoreCase(Cloud.name(a));
            View row = personRow(a, p, n.equals(owner) ? "· 👑" : null);
            if (!me) row.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle(n)
                    .setItems(new String[]{"⚔ Retar a un combate", "👤 Ver perfil"}, (dl, w) -> {
                        if (w == 1) { showUser(a, n); return; }
                        challenge(a, gid, n);
                    }).show());
            box.addView(row);
        }
        box.addView(a.button("➕ Meter a un amigo", 0xFF2E8A5B, v -> addMember(a, gid)));
        box.addView(a.button("Salir del guild", 0xFF8A2B2B, v -> new AlertDialog.Builder(a).setTitle("¿Salir del guild?")
                .setPositiveButton("Salir", (dl, w) -> {
                    try { call(a, "POST", "/api/social/group/leave", new JSONObject().put("group", gid), (ok, err) -> refreshGuild(a)); } catch (Exception ignored) { }
                }).setNegativeButton("Cancelar", null).show()));
    }

    static void addMember(MainActivity a, int gid) {
        call(a, "GET", "/api/social/friends", null, (ok, err) -> {
            JSONArray fr = ok != null ? ok.optJSONArray("friends") : null;
            if (fr == null || fr.length() == 0) { toast(a, "Primero añade amigos en Social", false); return; }
            String[] names = new String[fr.length()];
            for (int i = 0; i < names.length; i++) names[i] = fr.optJSONObject(i).optString("name");
            new AlertDialog.Builder(a).setTitle("¿A quién metes?").setItems(names, (dl, w) -> {
                try { call(a, "POST", "/api/social/group/add", new JSONObject().put("group", gid).put("name", names[w]), (o2, e2) -> toast(a, e2 != null ? e2 : names[w] + " ya está en el guild", e2 == null)); }
                catch (Exception ignored) { }
            }).show();
        });
    }

    /** Reto: crea una sala online y manda su codigo al grupo; el retado la acepta desde el chat. */
    static void challenge(MainActivity a, int gid, String who) {
        Game g = a.game;
        if (!g.hasPet() || g.dead != 0 || g.isAsleep() || !g.canBattle() || g.sick != 0) { toast(a, "Tu Digimon no puede pelear ahora", false); return; }
        a.select(0);
        a.challengeTarget = who;
        a.roomCodeListener = code -> sendMsg(a, gid, 1, who, code);
        a.onlineHost("battle");
    }

    // =============================================================== el mundillo: los Digimon del grupo juntos
    interface Emote { void send(String to, String emoji); }

    static class WorldView extends View {
        final MainActivity a;
        final Paint px = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG), p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final List<Mon> mons = new ArrayList<>();
        final Map<String, Mon> byName = new HashMap<>();
        final long start = SystemClock.uptimeMillis();
        Emote onEmote;
        long nextIdle = SystemClock.uptimeMillis() + 4000;

        static class Mon { String name; int digi, level; float x, dir = 1, pauseUntil; String bubble; long bubbleUntil; RectF rect = new RectF(); }

        float zoom = 1f;
        final android.view.ScaleGestureDetector pinch;
        // altura del Digimon (lo visible) segun su etapa, en fraccion de la habitacion: un bebe es pequeno y un Super Definitivo enorme
        static final float[] STAGE_H = {0.12f, 0.16f, 0.24f, 0.31f, 0.38f, 0.45f, 0.52f};

        WorldView(MainActivity a) {
            super(a);
            this.a = a;
            float saved = Game.prefs(a).getFloat("worldZoom", 1f);
            zoom = saved;
            pinch = new android.view.ScaleGestureDetector(a, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(android.view.ScaleGestureDetector det) {
                    zoom = Math.max(0.4f, Math.min(2.5f, zoom * det.getScaleFactor()));
                    Game.prefs(a).edit().putFloat("worldZoom", zoom).apply();
                    invalidate();
                    return true;
                }
            });
            px.setFilterBitmap(false);
            t.setTextAlign(Paint.Align.CENTER);
            t.setTypeface(Theme.font());
        }

        void setMembers(JSONArray mem) {
            String me = Cloud.name(getContext());
            Game mine = getContext() instanceof MainActivity ? ((MainActivity) getContext()).game : null;
            for (int i = 0; mem != null && i < mem.length(); i++) {
                JSONObject p = mem.optJSONObject(i);
                String n = p.optString("name");
                // el tuyo sale al momento de tu partida; los demas, de la base de datos (su partida guardada)
                if (mine != null && n.equalsIgnoreCase(me)) {
                    try { if (mine.hasPet() && mine.dead == 0) p.put("digi", mine.id).put("digiLevel", mine.level); else p.put("digi", JSONObject.NULL); } catch (Exception ignored) { }
                }
                Mon m = byName.get(n);
                if (m == null) {
                    m = new Mon(); m.name = n; m.x = 0.15f + rnd.nextFloat() * 0.7f; m.dir = rnd.nextBoolean() ? 1 : -1;
                    byName.put(n, m); mons.add(m);
                }
                // sin Digimon conocido (aun no lo ha subido, o no tiene): sale como un huevo con su nombre
                m.digi = p.isNull("digi") ? -1 : p.optInt("digi", -1); m.level = p.optInt("digiLevel", 1);
            }
        }

        void emote(String from, String to, String emoji) {
            Mon m = byName.get(from);
            if (m == null) return;
            Mon target = byName.get(to);
            if (target != null) m.dir = target.x > m.x ? 1 : -1;
            m.bubble = emoji; m.bubbleUntil = SystemClock.uptimeMillis() + 3500; m.pauseUntil = m.bubbleUntil;
            if (target != null && emoji.equals("❤")) { target.bubble = "♪"; target.bubbleUntil = SystemClock.uptimeMillis() + 2500; }
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            pinch.onTouchEvent(e);
            getParent().requestDisallowInterceptTouchEvent(true);
            if (e.getPointerCount() > 1 || pinch.isInProgress() || e.getAction() != MotionEvent.ACTION_DOWN) return true;
            for (Mon m : mons) {
                if (!m.rect.contains(e.getX(), e.getY())) continue;
                if (m.name.equalsIgnoreCase(Cloud.name(a))) { emote(m.name, null, "😊"); return true; }
                new AlertDialog.Builder(a).setTitle("Tu Digimon le dice a " + m.name + "…")
                        .setItems(new String[]{"❤  Cariño", "✖  Enfado", "?  Curiosidad"}, (dl, w) -> {
                            String emo = w == 0 ? "❤" : w == 1 ? "✖" : "?";
                            emote(Cloud.name(a), m.name, emo);
                            if (onEmote != null) onEmote.send(m.name, emo);
                        }).show();
                return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            long now = SystemClock.uptimeMillis();
            Bitmap bg = Data.homeBg(getContext(), 3);
            if (bg != null) {
                float sc = Math.max((float) w / bg.getWidth(), (float) h / bg.getHeight());
                float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
                Data.draw(c, bg, new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), px);
            }
            // charlas solas: de vez en cuando dos Digimon se dicen algo
            if (now > nextIdle && mons.size() >= 2) {
                Mon m1 = mons.get(rnd.nextInt(mons.size())), m2 = mons.get(rnd.nextInt(mons.size()));
                if (m1 != m2) emote(m1.name, m2.name, new String[]{"❤", "?", "♪", "!"}[rnd.nextInt(4)]);
                nextIdle = now + 5000 + rnd.nextInt(6000);
            }
            float ground = h * 0.9f;
            if (mons.isEmpty()) {
                t.setColor(Color.WHITE); t.setTextSize(14 * a.d);
                c.drawText("Aquí se juntan los Digimon del guild", w / 2f, h / 2f, t);
            }
            t.setColor(0x99FFFFFF); t.setTextSize(9 * a.d);
            c.drawText("pellizca para acercar o alejar", w / 2f, 12 * a.d, t);
            for (int i = 0; i < mons.size(); i++) {
                Mon m = mons.get(i);
                boolean walking = now > m.pauseUntil;
                if (walking) {
                    m.x += m.dir * 0.0012f;
                    if (m.x < 0.1f) { m.x = 0.1f; m.dir = 1; }
                    if (m.x > 0.9f) { m.x = 0.9f; m.dir = -1; }
                    if (rnd.nextInt(300) == 0) m.pauseUntil = now + 1000 + rnd.nextInt(2500);
                }
                if (m.digi < 0) {                                   // huevo que se tambalea
                    Bitmap egg = Data.item(getContext(), String.format("egg_%02d", Math.abs(m.name.hashCode()) % Math.max(1, Data.eggs.length)));
                    float ex = w / 2f + (w * m.x - w / 2f) * Math.min(1f, zoom), eb = ground - i % 3 * h * 0.04f;
                    if (egg != null) {
                        float es = h * STAGE_H[0] * zoom / egg.getHeight();
                        c.save();
                        c.rotate((float) Math.sin((now - start) / 260.0 + i) * 8, ex, eb);
                        Data.draw(c, egg, new RectF(ex - egg.getWidth() * es / 2, eb - egg.getHeight() * es, ex + egg.getWidth() * es / 2, eb), px);
                        c.restore();
                        m.rect.set(ex - egg.getWidth() * es / 2, eb - egg.getHeight() * es, ex + egg.getWidth() * es / 2, eb);
                    }
                    m.pauseUntil = now + 1000;
                    t.setColor(Color.WHITE); t.setTextSize(10 * a.d);
                    t.setShadowLayer(3, 0, 1, Color.BLACK);
                    c.drawText(m.name, ex, eb + 11 * a.d, t);
                    t.clearShadowLayer();
                    continue;
                }
                Bitmap b = Data.frame(getContext(), m.digi, walking ? "walk" : "idle", now - start + i * 137);
                if (b == null) continue;
                Data.Digi dd = Data.digi(m.digi);
                // se coloca por su CUERPO (no por el lienzo, que en los sprites nuevos incluye el hueco del ataque):
                // asi queda centrado donde camina y no se va a los lados; tamano segun su etapa y el pellizco
                float cx = w / 2f + (w * m.x - w / 2f) * Math.min(1f, zoom), bottom = ground - i % 3 * h * 0.04f;
                Data.Placed pl = Data.place(getContext(), m.digi, b, cx, bottom, h * STAGE_H[dd != null ? Math.min(dd.stage, 6) : 0] * (dd != null ? dd.size : 1) * zoom);
                c.save();
                if ((m.dir > 0) != Data.facesRight(m.digi)) c.scale(-1, 1, cx, 0);
                Data.draw(c, b, pl.dst, px);
                c.restore();
                float top = pl.body.top, bw = pl.body.width();
                m.rect.set(cx - bw / 2, top, cx + bw / 2, bottom);
                t.setColor(Color.WHITE); t.setTextSize(10 * a.d);
                t.setShadowLayer(3, 0, 1, Color.BLACK);
                c.drawText(m.name, cx, bottom + 11 * a.d, t);
                t.clearShadowLayer();
                if (m.bubble != null && now < m.bubbleUntil) {
                    float r = 14 * a.d, by = top - r - (float) Math.abs(Math.sin(now / 200.0)) * 4;
                    p.setColor(Color.WHITE);
                    c.drawCircle(cx, by, r, p);
                    int col = m.bubble.equals("❤") || m.bubble.equals("♪") ? 0xFFFF4D7A : m.bubble.equals("✖") ? 0xFFE53935 : 0xFF3949AB;
                    t.setColor(col); t.setTextSize(r * 1.2f);
                    c.drawText(m.bubble, cx, by + r * 0.42f, t);
                }
            }
            postInvalidateOnAnimation();
        }
    }
}
