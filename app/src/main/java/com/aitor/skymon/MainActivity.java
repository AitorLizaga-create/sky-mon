package com.aitor.skymon;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public class MainActivity extends Activity {
    // colores del tema elegido (Mas > Ajustes > Tema); se cargan al abrir
    static int BG = 0xFF101828, CARD = Theme.CARD, ACCENT = 0xFF7FE3B0, TEXT2 = 0xFF9FB3D9;

    static void applyTheme(Context c) {
        Theme.load(c);
        BG = Theme.BG; CARD = Theme.CARD; ACCENT = Theme.ACCENT; TEXT2 = Theme.TEXT2;
        Social.BG = Theme.BG; Social.CARD = Theme.CARD; Social.ACCENT = Theme.ACCENT; Social.TEXT2 = Theme.TEXT2;
    }
    final Handler handler = new Handler(Looper.getMainLooper());
    final Random rnd = new Random();
    float d;
    SharedPreferences prefs;
    Game game;

    private View pageHome, pageMap, pageGuide, pageMore, pageGuild, pageSocial, pageShop, pageGames, socialHost;
    private TextView segSocial, segGuild;
    ImageView avatarView;
    TextView avatarName;
    static final int PICK_AVATAR = 7;

    void invalidateNav() { for (TextView t : tabs) if (t != null) t.invalidate(); }

    void refreshAvatar() {
        if (avatarView == null) return;
        avatarName.setText(Cloud.on(this) ? Cloud.name(this) : "");
        android.graphics.Bitmap b = Social.myAvatar(this);
        if (b != null) avatarView.setImageBitmap(b);
        else if (game.hasPet()) { android.graphics.Bitmap sp = Data.icon(this, game.id); if (sp != null) avatarView.setImageDrawable(Data.crisp(this, sp)); }
    }

    void pickAvatar() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(i, "Elige tu foto"), PICK_AVATAR); } catch (Exception e) { say("No hay galería", false); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK_AVATAR && res == RESULT_OK && data != null && data.getData() != null) Social.setAvatar(this, data.getData());
    }
    private final TextView[] tabs = new TextView[9];
    private int currentTab = -1;
    FrameLayout overlay;
    private SceneView scene;
    private TextView headName, headEvo, banner, statsText;
    private LinearLayout mapList, guideList, moreList;
    private int guideFocus = -1;
    private boolean guideFilter = true;
    private int lastShownId = -2, lastCalling = 0, saveCounter = 0;
    boolean overlayBusy = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            int ev = game.catchUp();
            if (ev == Game.EV_CALL && game.calling != lastCalling && game.calling != 0) Sfx.error(MainActivity.this);
            lastCalling = game.calling;
            if (!Cloud.on(MainActivity.this)) { if (!overlayBusy) showLogin(); }
            else if (!overlayBusy) {
                if (!game.hasPet() || game.dead != 0) showEggPicker();
                else if (game.pendingEvolution >= 0) {
                    Data.Digi a = Data.digi(game.id), b = Data.digi(game.pendingEvolution);
                    showEvolution(game.deathEvo != 0 ? "¡En vez de morir… se transforma!" : a != null && b != null && b.stage > a.stage + 1 ? "¡Warp Digievolución!" : "¡Digievolución!");
                }
            }
            refresh();
            if (++saveCounter % 10 == 0) game.saveQuiet(MainActivity.this);
            if (saveCounter % 5 == 0) Social.pollChallenges(MainActivity.this);
            if (saveCounter % 15 == 3) Social.pollGuildUnread(MainActivity.this);
            if (saveCounter % 30 == 0) refreshAvatar();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        applyTheme(this);
        setTheme(Theme.isLight(Theme.BG) ? R.style.SkyMonLight : R.style.SkyMon);   // fondo claro: letras y controles oscuros
        super.onCreate(b);
        Theme.initFont(this);
        d = getResources().getDisplayMetrics().density;
        prefs = Game.prefs(this);
        Data.load(this);
        Data.app = getApplicationContext();
        Notifier.channels(this);
        Sfx.preload(this);
        game = Game.load(this);
        applyTheme(this);
        Shop.migrate(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(CARD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        pageHome = buildHome();
        pageMap = buildMap();
        pageGuide = buildGuide();
        pageMore = buildMore();
        pageGuild = Social.buildGuildPage(this);
        pageSocial = Social.buildPage(this);
        pageShop = Shop.buildPage(this);
        pageGames = Games.buildPage(this);
        pageTales = buildTalesPage();
        content.addView(pageHome); content.addView(pageMap); content.addView(pageGuide); content.addView(pageMore); content.addView(socialHost = buildSocialHost()); content.addView(pageShop); content.addView(pageGames); content.addView(pageTales);
        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        overlay.setClickable(true);
        content.addView(overlay);
        root.addView(navBar = buildNav(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (68 * d)));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom, left, right;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                top = bars.top; bottom = bars.bottom; left = bars.left; right = bars.right;
            } else {
                top = insets.getSystemWindowInsetTop(); bottom = insets.getSystemWindowInsetBottom();
                left = insets.getSystemWindowInsetLeft(); right = insets.getSystemWindowInsetRight();
            }
            v.setPadding(left, top, right, bottom);
            return insets;
        });
        setContentView(root);
        select(0);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    @Override protected void onResume() {
        super.onResume(); Updater.check(this, false); game.catchUp(); handler.removeCallbacks(tick); handler.post(tick); cloudCheck(); Social.profileSoon(this); refreshAvatar();
        AlertJob.appVisible = true; AlertJob.schedule(this, false);
        Notifier.clearError(this);                       // al entrar en el juego se quita el aviso fijo de error
        handler.postDelayed(() -> handleNotiIntent(getIntent()), 600);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); }

    /** Viene de tocar un aviso de mencion (abre ese guild) o de reto (entra en la sala). */
    private void handleNotiIntent(Intent i) {
        if (i == null) return;
        String code = i.getStringExtra("joinCode");
        int gid = i.getIntExtra("openGroup", -1);
        i.removeExtra("joinCode"); i.removeExtra("openGroup"); i.removeExtra("joinFrom");
        if (code != null && code.length() == 6) { select(0); onlineJoinCode(code); }
        else if (gid >= 0) Social.openGroup(this, gid);
    }

    @Override
    protected void onPause() {
        super.onPause();
        AlertJob.appVisible = false;
        handler.removeCallbacks(tick);
        game.saveQuiet(this);
        if (Cloud.on(this) && prefs.getLong("localAt", 0) > prefs.getLong("syncAt", 0)) Cloud.upload(this, null);
        Notifier.schedule(this, game);
    }

    // ================================================================== CUENTA (partida guardada en el servidor)

    private void reloadFromPrefs() {
        game = Game.load(this);
        scene.setGame(game);
        if (overlayBusy && game.hasPet() && game.dead == 0) closeOverlay();
        lastShownId = -2;
        refresh();
        Notifier.schedule(this, game);
    }

    /** Al abrir: si la partida de la nube es mas nueva (jugaste en otro movil) la carga; si cambiaron las dos, pregunta. */
    private void cloudCheck() {
        if (!Cloud.on(this)) return;
        Online.call(server(), "GET", "/api/account/data", null, Cloud.token(this), (ok, err) -> {
            if (err != null) { if (err.contains("sesión") || err.contains("existe")) Cloud.logout(this); return; }
            JSONObject data = ok.optJSONObject("data");
            long sAt = Cloud.serverTime(ok.optString("updated", null)), syncAt = prefs.getLong("syncAt", 0), localAt = prefs.getLong("localAt", 0);
            if (data == null || sAt <= syncAt + 2000) { if (localAt > syncAt) Cloud.upload(this, null); return; }
            if (localAt > syncAt) {
                JSONObject pet = data.optJSONObject("pet");
                new AlertDialog.Builder(this).setTitle("Tu partida cambió en otro sitio")
                        .setItems(new String[]{"☁ Usar la de la nube (" + Data.name(pet != null ? pet.optInt("id", -1) : -1) + ")", "📱 Quedarme con la de este móvil (" + Data.name(game.id) + ")"}, (d, w) -> {
                            if (w == 0) { Cloud.apply(this, data); reloadFromPrefs(); } else Cloud.upload(this, null);
                        }).show();
                return;
            }
            Cloud.apply(this, data); reloadFromPrefs();
        });
    }

    /** Pantalla de entrada: hay que tener cuenta para jugar. Si ya tenias un Digimon en este movil, se sube a tu cuenta. */
    private void showLogin() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setBackground(round(CARD, 26));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_fg);
        l.addView(logo, new LinearLayout.LayoutParams((int) (120 * d), (int) (120 * d)));
        TextView t = title("Sky-Mon");
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        TextView info = note("Entra con tu cuenta para jugar. Si aún no tienes, créala: solo nombre y contraseña." +
                (game.hasPet() && game.dead == 0 ? "\nTu " + Data.name(game.id) + " de este móvil se guardará en tu cuenta." : ""));
        info.setGravity(Gravity.CENTER);
        l.addView(info);
        android.widget.EditText n = new android.widget.EditText(this), pw = new android.widget.EditText(this);
        n.setHint("Nombre"); pw.setHint("Contraseña");
        pw.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        for (android.widget.EditText e : new android.widget.EditText[]{n, pw}) {
            e.setSingleLine(); e.setTextColor(Theme.TEXT); e.setHintTextColor(TEXT2); e.setTextSize(18);
            e.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
            e.setBackground(round(Theme.DARK, 14));
            e.setLayoutParams(wrap());
            l.addView(e);
        }
        l.addView(button("Entrar", 0xFF2E8A5B, v -> accountCall("/api/account/login", n.getText().toString().trim(), pw.getText().toString())));
        l.addView(button("Crear cuenta nueva", 0xFF2E5B8A, v -> accountCall("/api/account/register", n.getText().toString().trim(), pw.getText().toString())));
        l.addView(note("El nombre es único: nadie más puede usarlo. Mínimo 6 caracteres de contraseña."));
        sv.addView(l);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.setMargins((int) (14 * d), 0, (int) (14 * d), 0);
        select(0);
        openOverlay(sv, lp, false);
        overlay.setBackgroundColor(0xEE0B1020);
    }

    private void accountCall(String path, String name, String pass) {
        try {
            Online.call(server(), "POST", path, new JSONObject().put("name", name).put("pass", pass), (ok, err) -> {
                if (err != null) { Sfx.error(this); android.widget.Toast.makeText(this, err, android.widget.Toast.LENGTH_LONG).show(); return; }
                prefs.edit().putString("acctName", ok.optString("name")).putString("acctToken", ok.optString("token")).apply();
                closeOverlay();
                JSONObject data = ok.optJSONObject("data");
                JSONObject pet = data != null ? data.optJSONObject("pet") : null;
                boolean cloudPet = pet != null && pet.optInt("id", -1) >= 0;
                if (cloudPet && game.hasPet() && prefs.getLong("syncAt", 0) == 0) {
                    overlayBusy = true;      // que no salga el selector de huevo mientras eliges
                    new AlertDialog.Builder(this).setTitle("Hola, " + ok.optString("name")).setCancelable(false)
                            .setMessage("Tienes un Digimon en tu cuenta y otro en este móvil. ¿Con cuál sigues?")
                            .setPositiveButton("☁ " + Data.name(pet.optInt("id", -1)) + " (cuenta)", (dl, w) -> { overlayBusy = false; Cloud.apply(this, data); reloadFromPrefs(); })
                            .setNegativeButton("📱 " + Data.name(game.id) + " (móvil)", (dl, w) -> { overlayBusy = false; game.saveQuiet(this); Cloud.upload(this, null); })
                            .show();
                } else if (cloudPet) { Cloud.apply(this, data); reloadFromPrefs(); }
                else { game.saveQuiet(this); Cloud.upload(this, null); }        // cuenta nueva: se guarda lo que haya en este movil
                say("Hola, " + ok.optString("name"), true);
            });
        } catch (Exception ignored) { }
    }

    private void logout() {
        game.saveQuiet(this);
        Cloud.upload(this, (ok, err) -> {
            Cloud.logout(this);
            prefs.edit().remove("pet").remove("got").remove("seen").remove("bk0").remove("bk1").remove("syncAt").remove("localAt").remove("clockOffset").apply();
            Game.clockOffset = 0;
            game = new Game();
            scene.setGame(game);
            lastShownId = -2;
            refresh();
            select(0);
            showLogin();
        });
    }

    private View buildHome() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, (int) (6 * d), 0, (int) (12 * d));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding((int) (18 * d), (int) (4 * d), (int) (18 * d), (int) (2 * d));
        TextView logo = new TextView(this);
        logo.setText("SKY-MON");
        logo.setTextColor(ACCENT);
        logo.setTextSize(13);
        logo.setLetterSpacing(0.3f);
        logo.setTypeface(Theme.font());
        headName = new TextView(this);
        headName.setTextColor(Theme.TEXT);
        headName.setTextSize(26);
        headName.setTypeface(Theme.font());
        headName.setShadowLayer(12 * d, 0, 0, 0x887FE3B0);
        headEvo = new TextView(this);
        headEvo.setTextColor(ACCENT);
        headEvo.setTextSize(14);
        headEvo.setTypeface(Theme.font());
        head.addView(logo); head.addView(headName); head.addView(headEvo);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout me = new LinearLayout(this);
        me.setOrientation(LinearLayout.VERTICAL);
        me.setGravity(Gravity.CENTER_HORIZONTAL);
        me.setPadding(0, 0, (int) (14 * d), 0);
        avatarView = new ImageView(this);
        avatarView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(CARD);
        ring.setStroke((int) (2 * d), ACCENT);
        avatarView.setBackground(ring);
        avatarView.setClipToOutline(true);
        int pad = (int) (2 * d);
        avatarView.setPadding(pad, pad, pad, pad);
        me.addView(avatarView, new LinearLayout.LayoutParams((int) (52 * d), (int) (52 * d)));
        avatarName = new TextView(this);
        avatarName.setTextColor(Theme.TEXT);
        avatarName.setTextSize(11);
        avatarName.setTypeface(Theme.font());
        avatarName.setGravity(Gravity.CENTER);
        me.addView(avatarName);
        me.setOnClickListener(v -> { Sfx.tap(this); Social.showProfile(this); });
        top.addView(me);
        l.addView(top);

        FrameLayout box = new FrameLayout(this);
        GradientDrawable clip = round(CARD, 26);
        clip.setStroke((int) (3 * d), 0xFF2C3E66);
        box.setBackground(clip);
        box.setClipToOutline(true);
        scene = new SceneView(this);
        scene.setGame(game);
        scene.onBgChanged = () -> game.save(this);
        box.addView(scene);
        banner = new TextView(this);
        banner.setTextColor(Color.WHITE);
        banner.setTextSize(16);
        banner.setTypeface(Theme.font());
        banner.setGravity(Gravity.CENTER);
        banner.setPadding((int) (18 * d), (int) (8 * d), (int) (18 * d), (int) (8 * d));
        banner.setBackground(round(0xDD101828, 20));
        banner.setAlpha(0f);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        bp.topMargin = (int) (12 * d);
        box.addView(banner, bp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (310 * d), (int) (220 * d));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, (int) (6 * d), 0, (int) (10 * d));
        l.addView(box, lp);

        l.addView(buildActions());
        statsText = new TextView(this) {
            @Override protected void onDraw(Canvas c) { drawStats(c, this); if ("Señal".equals(Theme.frame)) postInvalidateDelayed(Theme.barShineDelay()); }
        };
        l.addView(statsText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (312 * d)));
        sv.addView(l);
        return sv;
    }

    private PixelButton alertBtn;

    /** Botonera estilo digivice: 5 arriba y 5 abajo, iconos pixelados blancos que se vuelven azules al pulsar. */
    private View buildActions() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding((int) (8 * d), (int) (6 * d), (int) (8 * d), (int) (6 * d));
        GradientDrawable panel = round(0xFF060B16, 22);
        panel.setStroke((int) (2 * d), 0xFF1B2640);
        grid.setBackground(panel);
        Object[][] acts = {
                {"status", "Estado", (Runnable) this::showStatus},
                {"food", "Comer", (Runnable) this::doFood},
                {"train", "Entrena", (Runnable) this::doTrain},
                {"battle", "Pelear", (Runnable) this::doBattleMenu},
                {"clean", "Limpiar", (Runnable) this::doClean},
                {"light", "Luz", (Runnable) this::doLight},
                {"heal", "Curar", (Runnable) this::doHeal},
                {"album", "Álbum", (Runnable) this::doAlbum},
                {"online", "Online", (Runnable) this::doOnline},
                {"alert", "Aviso", (Runnable) this::doAlert},
        };
        LinearLayout row = null;
        for (int i = 0; i < acts.length; i++) {
            if (i % 5 == 0) { row = new LinearLayout(this); grid.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (64 * d))); }
            Object[] a = acts[i];
            PixelButton pb = new PixelButton(this, (String) a[0], (String) a[1]);
            pb.onPress(() -> { Sfx.tap(this); ((Runnable) a[2]).run(); });
            if ("alert".equals(a[0])) alertBtn = pb;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins((int) (3 * d), (int) (3 * d), (int) (3 * d), (int) (3 * d));
            row.addView(pb, lp);
        }
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gl.setMargins((int) (10 * d), 0, (int) (10 * d), 0);
        grid.setLayoutParams(gl);
        return grid;
    }

    private void doFood() {
        if (!alive()) return;
        pickMenu("¿Qué le das?", 0xFFE8774A, new Object[][]{
                {"item:meat", "Carne", game.hunger >= 4 ? "¡Ya está lleno! Contaría como exceso" : "Llena un corazón de hambre", 0xFF8A3A22, (Runnable) this::doMeat},
                {"item:protein", "Vitamina", game.strength >= 4 ? "Tiene la fuerza al máximo" : "Llena un corazón de fuerza", 0xFF7A2A5A, (Runnable) this::doProtein},
        });
    }

    /**
     * Menu con el estilo del juego (cajas pixel del tema, como los botones de la pantalla): cada opcion es una caja
     * oscura con su icono, que se pone azul al pulsarla. Opcion = {icono ("item:meat" = dibujo de items/, o un icono
     * de PixelButton/Icons), titulo, subtitulo, color (reservado), accion}.
     */
    void pickMenu(String title, int accent, Object[][] opts) {
        android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (16 * d), (int) (16 * d), (int) (16 * d), (int) (12 * d));
        box.setBackground(Theme.box(Theme.CARD, d));                          // panel con el marco del tema
        TextView tt = new TextView(this);
        tt.setText(title);
        tt.setTextColor(Theme.ACCENT); tt.setTextSize(18); tt.setTypeface(Theme.font());
        tt.setGravity(Gravity.CENTER);
        tt.setPadding(0, 0, 0, (int) (10 * d));
        box.addView(tt);
        for (int i = 0; i < opts.length; i++) {
            Object[] o = opts[i];
            box.addView(menuRow((String) o[0], (String) o[1], (String) o[2], () -> { dlg.dismiss(); ((Runnable) o[4]).run(); }), menuLp());
            View last = box.getChildAt(box.getChildCount() - 1);
            last.setAlpha(0f); last.setTranslationY(10 * d);
            last.animate().alpha(1f).translationY(0).setStartDelay(40L * i).setDuration(180).start();
        }
        TextView close = new TextView(this);
        close.setText("Cancelar"); close.setTextColor(Theme.TEXT2); close.setTextSize(14); close.setTypeface(Theme.font());
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, (int) (10 * d), 0, (int) (2 * d));
        close.setOnClickListener(v -> dlg.dismiss());
        box.addView(close);
        dlg.setContentView(box);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout((int) (Math.min(getResources().getDisplayMetrics().widthPixels - 36 * d, 440 * d)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private LinearLayout.LayoutParams menuLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, (int) (4 * d), 0, (int) (4 * d));
        return lp;
    }

    private static final int MENU_BLUE = 0xFF3D9BFF, MENU_BLUE_BG = 0xFF0F2A55;

    /** Una fila de menu como los botones de la pantalla: caja oscura del tema, icono pixel, y azul al pulsar. */
    LinearLayout menuRow(String icon, String title, String sub, Runnable action) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding((int) (10 * d), (int) (9 * d), (int) (12 * d), (int) (9 * d));
        Theme.Box bx = new Theme.Box(Theme.DARK, d, false);
        bx.setStroke(1, Theme.BORDER);
        card.setBackground(bx);
        float[] press = {0};
        int[] pp = PixelButton.P.get(icon);
        View ic = new View(this) {
            final android.graphics.Bitmap bm = icon.startsWith("item:") ? Data.item(MainActivity.this, icon.substring(5)) : null;
            final Paint q = new Paint();
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                Theme.Box in = new Theme.Box(Theme.mix(0xFF000000, MENU_BLUE_BG, press[0]), d, false);
                in.setStroke(1, Theme.mix(Theme.BTN, MENU_BLUE, press[0]));
                in.setBounds(0, 0, (int) w, (int) h);
                in.draw(c);
                if (bm != null) {
                    float k = (float) Math.floor(Math.min((w - 12 * d) / bm.getWidth(), (h - 12 * d) / bm.getHeight()));
                    if (k < 1) k = Math.min((w - 12 * d) / bm.getWidth(), (h - 12 * d) / bm.getHeight());
                    q.setFilterBitmap(false);
                    c.drawBitmap(bm, null, new RectF(w / 2 - bm.getWidth() * k / 2, h / 2 - bm.getHeight() * k / 2, w / 2 + bm.getWidth() * k / 2, h / 2 + bm.getHeight() * k / 2), q);
                } else if (pp != null) {                                          // icono 16x16 de los botones de la pantalla
                    float cell = (float) Math.max(1, Math.floor(Math.min(w, h) * 0.7f / 16f));
                    float ox = (w - cell * 16) / 2f, oy = (h - cell * 16) / 2f;
                    q.setColor(Theme.mix(0xFFFFFFFF, MENU_BLUE, press[0]));
                    for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++)
                        if (((pp[y] >> (15 - x)) & 1) == 1) c.drawRect(ox + x * cell, oy + y * cell, ox + (x + 1) * cell + 0.5f, oy + (y + 1) * cell + 0.5f, q);
                } else Icons.draw(c, icon, new RectF(8 * d, 8 * d, w - 8 * d, h - 8 * d));
            }
        };
        card.addView(ic, new LinearLayout.LayoutParams((int) (48 * d), (int) (48 * d)));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding((int) (12 * d), 0, 0, 0);
        TextView a1 = new TextView(this);
        a1.setText(title); a1.setTextColor(Color.WHITE); a1.setTextSize(16); a1.setTypeface(Theme.font());
        txt.addView(a1);
        TextView a2 = null;
        if (sub != null && !sub.isEmpty()) {
            a2 = new TextView(this);
            a2.setText(sub); a2.setTextColor(Theme.TEXT2); a2.setTextSize(12); a2.setTypeface(Theme.font());
            txt.addView(a2);
        }
        card.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView arrow = new TextView(this);
        arrow.setText("▶"); arrow.setTextColor(Theme.BORDER); arrow.setTextSize(13);
        card.addView(arrow);
        final TextView sub2 = a2;
        Runnable paint = () -> {                                                   // normal / azul al pulsar
            float k = press[0];
            bx.setColor(Theme.mix(Theme.DARK, MENU_BLUE_BG, k));
            bx.setStroke(1, Theme.mix(Theme.BORDER, MENU_BLUE, k));
            a1.setTextColor(Theme.mix(0xFFFFFFFF, MENU_BLUE, k));
            arrow.setTextColor(Theme.mix(Theme.BORDER, MENU_BLUE, k));
            if (sub2 != null) sub2.setTextColor(Theme.mix(Theme.TEXT2, 0xFF9CC8FF, k));
            ic.invalidate();
        };
        card.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN: press[0] = 1; paint.run(); return true;
                case android.view.MotionEvent.ACTION_CANCEL: press[0] = 0; paint.run(); return true;
                case android.view.MotionEvent.ACTION_UP:
                    boolean in = e.getX() >= 0 && e.getY() >= 0 && e.getX() <= v.getWidth() && e.getY() <= v.getHeight();
                    if (!in) { press[0] = 0; paint.run(); return true; }
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    Sfx.tap(this);
                    v.postDelayed(() -> { press[0] = 0; paint.run(); action.run(); }, 90);
                    return true;
            }
            return true;
        });
        return card;
    }

    private void doAlbum() { select(3); }

    private void doOnline() {
        if (!alive()) return;
        if (game.isAsleep()) { say("Está durmiendo: enciende la luz para despertarlo", false); return; }
        pickMenu("Online", 0xFF3D9BFF, new Object[][]{
                {"online", "Crear sala", "Te da un código para tu amigo", 0, (Runnable) () -> onlineHost("battle")},
                {"online", "Unirme con un código", "Escribe el código de tu amigo", 0, (Runnable) this::onlineJoin},
        });
    }

    private void doAlert() {
        if (!game.hasPet()) { say("Elige un huevo", false); return; }
        String m;
        if (game.dead != 0) m = "Ha muerto…";
        else if (game.calling == 1) m = "Tiene hambre: dale carne";
        else if (game.calling == 2) m = "Le falta fuerza: vitamina o entrena";
        else if (game.calling == 3) m = "Tiene sueño: apaga la luz";
        else if (game.sick != 0) m = "Está enfermo: cúralo";
        else if (game.poops >= 4) m = "Hay muchas cacas: limpia";
        else { say("Todo bien, no necesita nada", true); return; }
        say(m, false);
    }

    private static final String[] HEART = {".##...##.", "####.####", "#########", "#########", ".#######.", "..#####..", "...###...", "....#...."};

    /** Corazon pixelado de 9x8 (lleno = color, vacio = gris oscuro), con brillo blanco arriba a la izquierda. */
    private void drawHeart(Canvas c, float x, float y, float cell, int color, Paint p) {
        for (int yy = 0; yy < 8; yy++) for (int xx = 0; xx < 9; xx++) {
            if (HEART[yy].charAt(xx) != '#') continue;
            p.setColor(color != 0xFF2C3650 && yy == 1 && xx == 1 ? 0xFFFFFFFF : color);
            c.drawRect(x + xx * cell, y + yy * cell, x + (xx + 1) * cell + 0.5f, y + (yy + 1) * cell + 0.5f, p);
        }
    }

    /** Escribe en una linea y, si no cabe en maxW, reduce la letra lo justo (nada de frases cortadas). */
    private static void fitText(Canvas c, String s, float x, float y, float maxW, Paint t) {
        float size = t.getTextSize();
        float tw = t.measureText(s);
        if (tw > maxW) t.setTextSize(size * maxW / tw);
        c.drawText(s, x, y, t);
        t.setTextSize(size);
    }

    private void drawStats(Canvas c, View v) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(Theme.font());
        float w = v.getWidth(), h = v.getHeight();
        GradientDrawable panel = round(CARD, 22);
        panel.setBounds((int) (12 * d), (int) (6 * d), (int) (w - 12 * d), (int) (h - 6 * d));
        panel.draw(c);
        if (!game.hasPet()) return;
        // en Normal los errores de cuidado no se ven (como en el vpet): esa fila pasa a ser el % de victorias
        boolean ez = easy(this);
        int pct = game.battlesStage > 0 ? game.winsStage * 100 / game.battlesStage : 0;   // los de esta etapa (los que cuentan)
        int pw = game.power(), pwMax = Math.max(1, Game.power(game.id, game.levelCap()));
        int[][] rows = {{game.hunger, 4, 0}, {game.strength, 4, 0}, {game.effort, 4, 0},
                ez ? new int[]{Math.min(game.careMistakes, 10), 10, 0xFFAB47BC} : new int[]{(pct + 5) / 10, 10, 0xFF66BB6A},
                {Math.min(game.training / 10, 20), 20, 0xFF42A5F5},
                {Math.min(pw, pwMax), pwMax, 0xFFFFC42E}};
        String[] names = {"Hambre", "Fuerza", "Esfuerzo", ez ? "Errores" : "Victorias", "Entreno", "Poder"};
        String[] vals = {"", "", "", ez ? "" + game.careMistakes : pct + "%", Game.trainingText(game.training), "⚡" + pw};
        float bx = 128 * d, vx = w - 28 * d;
        android.graphics.Bitmap hFull0 = Data.item(this, "heart_yellow"), hFull1 = Data.item(this, "heart_red"), hFull2 = Data.item(this, "heart_blue"), hEmpty = Data.item(this, "heart_empty");
        Paint px = new Paint();                                    // corazones pixel art sin suavizar
        for (int r = 0; r < 6; r++) {
            float y = (34 + r * 36) * d;
            t.setColor(Theme.TEXT); t.setTextSize(14 * d); t.setTextAlign(Paint.Align.LEFT);
            fitText(c, names[r], 28 * d, y + 6 * d, bx - 34 * d, t);
            if (r < 3) {                    // hambre (amarillos), fuerza (rojos) y esfuerzo (azules) en corazones, como en el vpet
                android.graphics.Bitmap full = r == 0 ? hFull0 : r == 1 ? hFull1 : hFull2;
                float hs = 24 * d;
                for (int k = 0; k < 4; k++) {
                    android.graphics.Bitmap hb = k < rows[r][0] ? full : hEmpty;
                    if (hb == null) continue;
                    float hw = hs * hb.getWidth() / hb.getHeight();
                    Data.draw(c, hb, new RectF(bx + k * (hw + 8 * d), y - hs / 2 - 1 * d, bx + k * (hw + 8 * d) + hw, y + hs / 2 - 1 * d), px);
                }
                continue;
            }
            // barra pixel art por bloques (con luz arriba) y el valor a la derecha
            Theme.pixelBar(c, new RectF(bx, y - 10 * d, vx - 52 * d, y + 10 * d), rows[r][0] / (float) rows[r][1], rows[r][2], d);
            t.setTextSize(13 * d); t.setTextAlign(Paint.Align.RIGHT); t.setColor(r == 5 ? 0xFFFFE066 : Theme.TEXT);
            c.drawText(vals[r], vx, y + 5 * d, t);
        }
        t.setTextAlign(Paint.Align.LEFT);
        int winPct = game.battlesStage > 0 ? game.winsStage * 100 / game.battlesStage : 0;
        String tn = Game.TIER_NAME[Game.tier(game.id)];
        t.setTextSize(13 * d); t.setColor(TEXT2);
        fitText(c, "Nv " + Math.min(game.level, game.levelCap()) + "/" + game.levelCap() + (tn.isEmpty() ? "" : "  ·  " + tn)
                + "  ·  " + (game.atLevelCap() ? "nivel máximo" : "Exp " + game.xp + "/" + game.xpForNext()), 28 * d, h - 50 * d, w - 56 * d, t);
        fitText(c, game.weight + " g  ·  " + game.age + " días  ·  " + Data.STAGES[Math.min(game.stage(), 6)] + "  ·  esta etapa: " + game.battlesStage + " combates (" + winPct + "%)", 28 * d, h - 26 * d, w - 56 * d, t);
    }

    void refresh() {
        if (game.hasPet()) {
            headName.setText(Data.name(game.id));
            int rem = game.evolutionRemaining();
            String evo;
            if (game.dead != 0) evo = "Ha muerto…";
            else if (rem < 0) evo = "✨ Forma final";
            else if (rem == 0) evo = "✨ ¡Va a digievolucionar!";
            else {
                int m = rem / 60, dd = m / 1440, hh = (m % 1440) / 60, mm = m % 60;
                evo = "⏳ Digievoluciona en " + (dd > 0 ? dd + " d " : "") + (hh > 0 || dd > 0 ? hh + " h " : "") + mm + " min";
            }
            // modo Facil: tambien dice en que se convertiria ahora mismo
            if (easy(this) && rem >= 0 && game.dead == 0) {
                int nx = game.evolutionCandidate();
                evo += nx >= 0 ? "  →  " + Data.name(nx) : "  →  (ninguna aún)";
            }
            if (game.frozen != 0) evo = "❄ Congelado: el tiempo no corre";
            else if (game.calling == 1) evo = "❗ Tiene hambre";
            else if (game.calling == 2) evo = "❗ Le falta fuerza";
            else if (game.calling == 3) evo = "💤 Tiene sueño: apaga la luz";
            headEvo.setText(evo);
        } else { headName.setText("Elige un huevo"); headEvo.setText(""); }
        statsText.invalidate();
        if (alertBtn != null) alertBtn.setAlert(game.hasPet() && game.dead == 0 && (game.calling != 0 || game.sick != 0));
        if (game.id != lastShownId) { lastShownId = game.id; markGot(game.id); if (guideFocus < 0) buildGuideList(); }
    }

    void say(String msg, boolean good) {
        if (good) Sfx.ok(this); else Sfx.error(this);
        banner.setText((good ? "✅ " : "⚠️ ") + msg);
        banner.animate().cancel();
        banner.setTranslationY(-30 * d);
        banner.animate().alpha(1f).translationY(0).setStartDelay(0).setDuration(220).setInterpolator(new OvershootInterpolator(2f))
                .withEndAction(() -> banner.animate().alpha(0f).setStartDelay(1600).setDuration(400).start()).start();
    }

    private boolean alive() {
        if (!game.hasPet() || game.dead != 0) { say("Primero elige un huevo", false); return false; }
        return true;
    }

    private void doMeat() {
        if (!alive()) return;
        int r = game.feedMeat();
        if (r == 1) { scene.react("eat", "meat", 2400); scene.face(0, 2400); say("¡Ñam ñam!", true); }
        else if (r == 2) { scene.react("eat", "meat", 2400); scene.face(3, 2400); say("¡Estaba lleno! Exceso de comida (" + game.overfeed + ")", false); }
        else say("Está durmiendo", false);
        game.save(this);
    }

    private void doProtein() {
        if (!alive()) return;
        if (game.feedProtein()) { scene.react("eat", "protein", 2400); scene.face(0, 2400); say("+ fuerza", true); }
        else { if (!game.isAsleep()) scene.face(3, 1500); say(game.isAsleep() ? "Está durmiendo" : "Tiene la fuerza al máximo", false); }
        game.save(this);
    }

    private void doHeal() {
        if (!alive()) return;
        if (game.heal()) { scene.react("eat", "medicine", 2000); scene.face(1, 2000); say("¡Curado!", true); } else say("No está enfermo", false);
        game.save(this);
    }

    private void doLight() {
        if (!alive()) return;
        game.toggleLight();
        say(game.lightsOn != 0 ? "Luz encendida" : "Luz apagada: a dormir", true);
        game.save(this);
    }

    private void doClean() {
        if (!alive()) return;
        if (game.poops == 0) { say("No hay cacas", false); return; }
        game.clean();
        scene.react("win", null, 1200);
        scene.face(1, 1600);
        say("¡Limpio!", true);
        game.save(this);
    }

    private void doTrain() {
        if (!alive()) return;
        if (game.isAsleep()) { say("Está durmiendo", false); return; }
        if (game.stage() == 0) { say("Es muy pequeño para entrenar", false); return; }
        TrainView tv = new TrainView(this, game.stage(), game.id);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (380 * d), Gravity.CENTER);
        lp.setMargins((int) (14 * d), 0, (int) (14 * d), 0);
        openOverlay(tv, lp, true);
        tv.setListener(power -> {
            closeOverlay();
            game.addTraining(power);
            scene.react(power >= 3 ? "win" : "attack", null, 1500);
            scene.face(power >= 3 ? 0 : 1, 1500);
            String[] txt = {"", "Flojo… +0,2", "Regular +0,4", "¡Bien! +0,6", "¡PERFECTO! +1"};
            say(txt[power] + "  (entrenos " + Game.trainingText(game.training) + ")", power >= 2);
            game.save(this);
            if (power == 4) { Social.add(this, "perfects", 1); Social.checkAchievements(this); }
        });
    }

    private void doBattleMenu() {
        if (!alive()) return;
        if (game.isAsleep()) { say("Está durmiendo: enciende la luz para despertarlo", false); return; }
        if (!game.canBattle()) { say("Aún es muy pequeño para pelear", false); return; }
        if (game.sick != 0) { say("Está enfermo: cúralo primero", false); return; }
        Data.Area a = Data.areas.get(Math.min(game.areaCur, Data.areas.size() - 1));
        pickMenu("¿Contra quién?", 0xFFFF5C8A, new Object[][]{
                {"battle", "Combate libre", "Un rival de su misma etapa", 0, (Runnable) () -> startBattle(false)},
                {"map", "Aventura: " + a.name, game.areaWins >= 3 ? "¡Toca el JEFE de la zona!" : game.areaWins + "/3 hasta el jefe", 0, (Runnable) () -> startBattle(true)},
                {"tower", "Torre infinita", "Piso " + game.towerFloor + "  ·  récord " + game.towerBest + "  ·  jefe cada 5", 0, (Runnable) this::towerBattle},
                {"play", "Modo Arcade", "Combates seguidos", 0, (Runnable) () -> Social.showArcade(this)},
        });
    }

    /** Combates de zona que quedan seguidos (los 3 antes del jefe van de una tirada; si pierdes se corta). */
    private int areaChain = 0;
    private boolean gotItem;

    private void startBattle(boolean area) {
        if (area) areaChain = game.areaWins >= 3 ? 1 : 3 - game.areaWins;
        battleNow(area);
    }

    private void battleNow(boolean area) {
        int enemy, level, bonus = 0, dropChance;
        boolean boss = false;
        Data.Area a = Data.areas.get(Math.min(game.areaCur, Data.areas.size() - 1));
        if (area) {
            // el nivel de los rivales sube con la zona, dentro del maximo de su etapa
            float prog = game.areaCur / (float) Math.max(1, Data.areas.size() - 1);
            if (game.areaWins >= 3) { boss = true; enemy = a.boss; int cap = Game.levelCap(enemy); level = Math.min(cap, 1 + Math.round((cap - 1) * prog) + cap / 5); bonus = 10; dropChance = 40; }
            else { enemy = a.pool[rnd.nextInt(a.pool.length)]; int cap = Game.levelCap(enemy); level = Math.min(cap, 1 + Math.round((cap - 1) * prog) + rnd.nextInt(3)); dropChance = 8; }
        } else {
            int st = game.stage();
            java.util.List<Integer> same = new java.util.ArrayList<>();
            for (Data.Digi g : Data.digis) if (g.stage == st && g.id != game.id) same.add(g.id);
            enemy = same.isEmpty() ? game.id : same.get(rnd.nextInt(same.size()));
            // nivel al azar entre 1 y el tuyo +1 (sin pasar del maximo de su etapa): si vas a tope, ganas casi siempre
            level = 1 + rnd.nextInt(Math.max(1, Math.min(Game.levelCap(enemy), game.level + 1)));
            dropChance = 5;
        }
        markSeen(enemy);
        boolean win = game.battleAgainst(enemy, level, bonus, area);
        int coins = Social.battleCoins(this, game, enemy, win);
        String r1, r2 = "";
        if (area && win) {
            if (boss) {
                game.areaUnlocked = Math.max(game.areaUnlocked, Math.min(game.areaCur + 1, Data.areas.size() - 1));
                game.areaWins = 0;
                r1 = "¡Zona superada!";
                if (game.areaCur >= Data.areas.size() - 1) Social.max(this, "lastBoss", 1);
                else {                                   // pasa sola a la siguiente zona (desde el Mapa puedes volver atras)
                    game.areaCur = game.areaCur + 1;
                    r1 = "¡Zona superada! → " + Data.areas.get(game.areaCur).name;
                }
            } else { game.areaWins++; r1 = "+" + game.lastXp + " exp  ·  " + game.areaWins + "/3 hasta el jefe" + (game.areaWins < 3 ? "  ·  ¡siguiente!" : "  ·  ¡ahora el JEFE!"); }
        } else r1 = game.lastLevelUp ? "¡Sube a nivel " + game.level + "!" : "+" + game.lastXp + " exp";
        if (win) {
            int got = game.rollDigimental(dropChance);
            if (got >= 0) { r2 = "¡Has conseguido un Digimental!"; gotItem = true; }
            else if (area) r2 = "+1 esfuerzo";
        } else r2 = game.sick != 0 ? "Se ha puesto enfermo" : "";
        r2 = (r2.isEmpty() ? "" : r2 + "  ·  ") + "+" + coins + " 🪙";
        Social.onBattle(this, win);
        game.save(this);
        android.graphics.Bitmap bg = area ? Data.areaBg(this, game.areaCur) : Data.battleBg(this, rnd.nextInt(Math.max(1, Data.battleBgCount(this))));
        BattleView bv = new BattleView(this, game.id, enemy, win, bg, (boss ? "¡JEFE! " : "VS ") + Data.name(enemy));
        bv.setLevels(game.level, level);
        bv.setResultText(r1, r2);
        openOverlay(bv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
        // en la aventura los 3 combates van seguidos: al acabar uno empieza el siguiente (si ganas y no toca el jefe)
        final boolean lvl = game.lastLevelUp, item = gotItem;
        gotItem = false;
        Sfx.battleStart(this);
        final boolean more = area && win && !boss && --areaChain > 0 && game.areaWins < 3 && !game.isAsleep() && game.sick == 0 && game.dead == 0;
        if (!more) areaChain = 0;
        bv.setListener(() -> {
            closeOverlay();
            if (lvl) Sfx.levelUp(this); else if (item) Sfx.itemGet(this);
            if (more) battleNow(true);
            else scene.face(win ? 0 : 2, 2200);
        });
    }

    // ================================================================== TORRE INFINITA

    /**
     * Torre infinita: cada piso un combate; cada 5 pisos un JEFE. Si ganas subes y se guarda; si pierdes vuelves
     * al piso despues del ultimo jefe que venciste. Cada 10 pisos los rivales son de una etapa mas.
     */
    private void towerBattle() {
        if (!alive()) return;
        if (game.isAsleep()) { say("Está durmiendo: enciende la luz para despertarlo", false); return; }
        if (game.sick != 0) { say("Está enfermo: cúralo primero", false); return; }
        int f = Math.max(1, game.towerFloor);
        boolean boss = f % 5 == 0;
        int st = Math.min(6, Math.max(1, game.stage()) + (f - 1) / 10 + (boss ? 1 : 0));
        java.util.List<Integer> pool = new java.util.ArrayList<>();
        for (Data.Digi g : Data.digis) if (g.stage == st && g.id != game.id) pool.add(g.id);
        if (pool.isEmpty()) for (Data.Digi g : Data.digis) if (g.stage == Math.max(1, game.stage())) pool.add(g.id);
        int enemy = pool.get(rnd.nextInt(pool.size()));
        int cap = Game.levelCap(enemy);
        int level = boss ? cap : Math.max(1, Math.min(cap, Math.round(cap * (0.25f + 0.08f * ((f - 1) % 10)))));
        markSeen(enemy);
        boolean win = game.battleAgainst(enemy, level, boss ? 10 : 0, false);
        int coins = Social.battleCoins(this, game, enemy, win);
        String r1, r2;
        if (win) {
            game.towerFloor = f + 1;
            boolean rec = f > game.towerBest;
            game.towerBest = Math.max(game.towerBest, f);
            int extra = boss ? 20 + f : 0;
            if (extra > 0) Social.add(this, "coins", extra);
            r1 = boss ? "¡Jefe del piso " + f + " vencido! Se guarda aquí" : "¡Piso " + f + " superado!" + (rec ? "  ·  ¡récord!" : "");
            r2 = "+" + game.lastXp + " exp  ·  +" + (coins + extra) + " 🪙";
        } else {
            int back = Math.max(1, ((f - 1) / 5) * 5 + 1);
            game.towerFloor = back;
            r1 = "Caíste en el piso " + f;
            r2 = "Vuelves al piso " + back + (game.sick != 0 ? "  ·  se ha puesto enfermo" : "") + "  ·  +" + coins + " 🪙";
        }
        Social.onBattle(this, win);
        game.save(this);
        BattleView bv = new BattleView(this, game.id, enemy, win, Data.battleBg(this, rnd.nextInt(Math.max(1, Data.battleBgCount(this)))),
                (boss ? "🗼 JEFE · piso " : "🗼 Piso ") + f + " · " + Data.name(enemy));
        bv.setLevels(game.level, level);
        bv.setResultText(r1, r2);
        openOverlay(bv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
        final boolean lvl = game.lastLevelUp;
        Sfx.battleStart(this);
        bv.setListener(() -> {
            closeOverlay();
            if (lvl) Sfx.levelUp(this);
            scene.face(win ? 0 : 2, 2200);
            if (win && alive() && !game.isAsleep() && game.sick == 0)
                pickMenu("🗼 Torre · piso " + game.towerFloor, 0xFFB388FF, new Object[][]{
                        {"tower", game.towerFloor % 5 == 0 ? "¡Subir al JEFE!" : "Subir al piso " + game.towerFloor, "Récord: piso " + game.towerBest, 0xFF5B3A8A, (Runnable) this::towerBattle},
                        {"home", "Bajar y descansar", "Tu progreso se queda guardado", 0xFF2C3E66, (Runnable) () -> { }},
                });
        });
    }

    // ================================================================== TALES (prototipo de combate)

    /** Tales: el modo historia (novela visual); los combates de emblemas salen dentro de la historia. */
    private boolean talesLandscape;
    private View navBar;

    /** El modo historia se juega en horizontal y a pantalla completa; al salir vuelve a vertical. */
    private void talesOrientation(boolean on) {
        talesLandscape = on;
        setRequestedOrientation(on ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                   : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        if (navBar != null) navBar.setVisibility(on ? View.GONE : View.VISIBLE);   // la barra de abajo no se ve en Tales
        View dv = getWindow().getDecorView();
        if (on) dv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        else dv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
    }

    private void openTales(String chapter) {
        talesOrientation(true);
        FrameLayout.LayoutParams full = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        StoryView sv = new StoryView(this, chapter, new StoryView.Host() {
            @Override public void battle(int[] allies, int[] enemies, android.graphics.Bitmap bg, TalesView.ResultListener onResult) {
                if (bg == null) bg = Data.areaBg(MainActivity.this, game.areaCur);
                TalesView tv = new TalesView(MainActivity.this, allies, enemies, bg);
                if (game.hasPet() && game.dead == 0) tv.setProgress(Math.min(game.level, game.levelCap()), game.xp, game.xpForNext());
                tv.setListener(() -> overlay.removeView(tv));                       // salir del combate: vuelves a la historia
                tv.setResultListener(won -> {
                    if (won) {                                                     // premios de la pantalla de victoria
                        if (game.hasPet() && game.dead == 0) game.gainXp(tv.xpGain());
                        Social.add(MainActivity.this, "coins", tv.coinGain());
                        game.save(MainActivity.this);
                    }
                    overlay.removeView(tv); onResult.onResult(won);
                });
                overlay.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            @Override public void cinematic(String name, Runnable done) {
                ClashCinematic cv = new ClashCinematic(MainActivity.this, name, () -> { overlay.removeView(cvHolder[0]); done.run(); });
                cvHolder[0] = cv;
                overlay.addView(cv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            private final View[] cvHolder = new View[1];
            @Override public void close() { closeOverlay(); }
        });
        openOverlay(sv, full, false);
    }

    // ================================================================== ESTADO (backup, congelar, hora)

    private static String hhmm(int sec) { return String.format("%02d:%02d", sec / 3600, (sec / 60) % 60); }

    private void showStatus() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = column();
        l.setBackground(round(CARD, 26));
        boolean pet = game.hasPet() && game.dead == 0;
        if (pet) {
            Data.Digi dg = Data.digi(game.id);
            TextView nm = new TextView(this);
            nm.setText(Data.name(game.id));
            nm.setTextColor(Color.WHITE); nm.setTextSize(26); nm.setTypeface(Theme.font());
            nm.setGravity(Gravity.CENTER);
            nm.setShadowLayer(0.01f, 2 * d, 2 * d, 0xFF000000);
            l.addView(nm);
            String tn = Game.TIER_NAME[Game.tier(game.id)];
            TextView stg = new TextView(this);
            stg.setText(Data.STAGES[Math.min(game.stage(), 6)] + (tn.isEmpty() ? "" : "  ·  " + tn) + (dg != null && !dg.attr.isEmpty() ? "  ·  " + dg.attr : ""));
            stg.setTextColor(Theme.ACCENT); stg.setTextSize(14); stg.setTypeface(Theme.font());
            stg.setGravity(Gravity.CENTER);
            l.addView(stg);
            l.addView(artView(game.id, dg != null ? dg.attr : ""), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (230 * d)));
            LinearLayout chips = new LinearLayout(this);
            chips.addView(statChip("⚡ PODER", String.valueOf(game.power())), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            chips.addView(statChip("🎂 EDAD", game.age + (game.age == 1 ? " día" : " días")), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            l.addView(chips);
            // detalles (escondidos): lo que antes salia aqui, por si hace falta mirar por que no evoluciona
            TextView more = note(Data.name(game.id) + "  ·  Nv " + Math.min(game.level, game.levelCap()) + "/" + game.levelCap() + "  ·  " + game.weight + " g"
                    + "\n🏋 Entrenos " + Game.trainingText(game.training) + (easy(this) ? "  ·  errores de cuidado " + game.careMistakes : "")
                    + "\nEn esta etapa: " + game.battlesStage + " combates, " + game.winPct() + "% victorias"
                    + "\nExcesos de comida " + game.overfeed + "  ·  despertado de noche " + game.sleepDisturb
                    + "\nCombates totales " + game.battlesTotal + "  ·  victorias " + game.winsTotal);
            more.setVisibility(View.GONE);
            TextView tog = new TextView(this);
            tog.setText("📊 Ver detalles ▾"); tog.setTextColor(Theme.TEXT2); tog.setTextSize(13); tog.setTypeface(Theme.font());
            tog.setGravity(Gravity.CENTER); tog.setPadding(0, (int) (8 * d), 0, (int) (4 * d));
            tog.setOnClickListener(v -> { boolean on = more.getVisibility() != View.VISIBLE; more.setVisibility(on ? View.VISIBLE : View.GONE); tog.setText(on ? "📊 Ocultar detalles ▴" : "📊 Ver detalles ▾"); });
            l.addView(tog);
            l.addView(more);
        } else {
            l.addView(title("Estado"));
            l.addView(note("Ahora mismo no tienes Digimon. Puedes sacar uno de tus disquetes."));
        }
        l.addView(section("💾 Backups"));
        l.addView(backupGrid(true));
        l.addView(note("Toca un disquete para guardar a tu Digimon o sacarlo (en el disquete el tiempo no corre). Si brilla en dorado, puede hacer Jogress con el tuyo."));
        l.addView(button("Cerrar", Theme.BTN, v -> closeOverlay()));
        sv.addView(l);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.setMargins((int) (14 * d), (int) (14 * d), (int) (14 * d), (int) (14 * d));
        openOverlay(sv, lp, true);
    }

    /** Caja pequena del estilo del juego con un dato (PODER / EDAD). */
    private View statChip(String label, String value) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));
        Theme.Box bx = new Theme.Box(Theme.DARK, d, false);
        bx.setStroke(1, Theme.BORDER);
        b.setBackground(bx);
        TextView t1 = new TextView(this);
        t1.setText(label); t1.setTextColor(Theme.TEXT2); t1.setTextSize(11); t1.setTypeface(Theme.font()); t1.setLetterSpacing(0.1f);
        TextView t2 = new TextView(this);
        t2.setText(value); t2.setTextColor(Color.WHITE); t2.setTextSize(20); t2.setTypeface(Theme.font());
        b.addView(t1); b.addView(t2);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding((int) (4 * d), (int) (6 * d), (int) (4 * d), 0);
        wrap.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    /** El Digimon en grande: primero su sprite pixel y, cuando llega, el arte de la API (se funde encima). */
    private View artView(int id, String attr) {
        int col = "Vaccine".equals(attr) ? 0xFF3D9BFF : "Data".equals(attr) ? 0xFF3DDC84 : "Virus".equals(attr) ? 0xFFB04DFF : 0xFFFFC83A;
        android.graphics.Bitmap[] art = {DigiArt.cached(this, id)};
        long[] artAt = {art[0] != null ? 0 : -1};
        View v = new View(this) {
            final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
            final android.graphics.Bitmap sp = Data.sprite(MainActivity.this, id);
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                long now = android.os.SystemClock.uptimeMillis();
                float cx = w / 2, cy = h / 2;
                float pulse = 0.8f + 0.2f * (float) Math.sin(now / 700.0);
                q.setShader(new android.graphics.RadialGradient(cx, cy, h * 0.55f, ((int) (120 * pulse) << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, android.graphics.Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, h * 0.55f, q);
                q.setShader(null);
                float fade = artAt[0] < 0 ? 0 : artAt[0] == 0 ? 1 : Math.min(1, (now - artAt[0]) / 450f);
                float bob = (float) Math.sin(now / 600.0) * 3 * d;
                if (sp != null && fade < 1) {                                  // sprite pixel
                    int[] bb = Data.bbox(sp);
                    android.graphics.Rect src = bb[2] > bb[0] ? new android.graphics.Rect(bb[0], bb[1], bb[2] + 1, bb[3] + 1) : new android.graphics.Rect(0, 0, sp.getWidth(), sp.getHeight());
                    float k = (float) Math.floor(Math.min(w * 0.6f / src.width(), h * 0.7f / src.height()));
                    if (k < 1) k = Math.min(w * 0.6f / src.width(), h * 0.7f / src.height());
                    float sw = src.width() * k, sh = src.height() * k;
                    q.setFilterBitmap(false);
                    q.setAlpha((int) (255 * (1 - fade)));
                    c.save();
                    if (Data.facesRight(id)) c.scale(-1, 1, cx, 0);
                    c.drawBitmap(sp, src, new RectF(cx - sw / 2, cy - sh / 2 + bob, cx + sw / 2, cy + sh / 2 + bob), q);
                    c.restore();
                    q.setAlpha(255);
                }
                if (art[0] != null && fade > 0) {                              // arte de la API
                    android.graphics.Bitmap b = art[0];
                    float k = Math.min(w * 0.86f / b.getWidth(), h * 0.92f / b.getHeight());
                    float aw = b.getWidth() * k, ah = b.getHeight() * k;
                    q.setFilterBitmap(true);
                    q.setAlpha((int) (255 * fade));
                    c.drawBitmap(b, null, new RectF(cx - aw / 2, cy - ah / 2 + bob, cx + aw / 2, cy + ah / 2 + bob), q);
                    q.setAlpha(255);
                    t.setTypeface(Theme.font()); t.setTextSize(9 * d); t.setColor(0x66FFFFFF); t.setTextAlign(Paint.Align.RIGHT);
                    c.drawText(DigiArt.source(MainActivity.this, id), w - 6 * d, h - 4 * d, t);
                }
                postInvalidateOnAnimation();
            }
        };
        if (art[0] == null) DigiArt.load(this, id, b -> { if (b != null) { art[0] = b; artAt[0] = android.os.SystemClock.uptimeMillis(); v.invalidate(); } });
        return v;
    }

    // ---- backups: 8 disquetes
    private Game backupAt(int slot) {
        String raw = prefs.getString(Game.BK_KEYS[slot], null);
        if (raw == null) return null;
        try { Game st = new Game(); st.fromJson(new JSONObject(raw)); return st.hasPet() && st.dead == 0 ? st : null; } catch (Exception e) { return null; }
    }

    /** Rejilla de 8 disquetes (4 x 2). fromStatus: se abre desde Estado (al terminar se vuelve a abrir). */
    private View backupGrid(boolean fromStatus) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        boolean pet = game.hasPet() && game.dead == 0;
        LinearLayout row = null;
        for (int i = 0; i < Game.BK_KEYS.length; i++) {
            if (i % 4 == 0) { row = new LinearLayout(this); grid.addView(row); }
            final int slot = i;
            Game st = backupAt(i);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            Floppy fl = new Floppy(this, i);
            fl.set(st != null ? st.id : -1, st != null && pet && Game.jogressTarget(game.id, st.id) >= 0);
            cell.addView(fl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (74 * d)));
            TextView nm = new TextView(this);
            nm.setText(st != null ? Data.name(st.id) : "vacío");
            nm.setTextColor(st != null ? Color.WHITE : Theme.TEXT2); nm.setTextSize(10.5f); nm.setTypeface(Theme.font());
            nm.setGravity(Gravity.CENTER); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cell.addView(nm);
            if (st != null) {
                TextView lv = new TextView(this);
                lv.setText("Nv " + st.level); lv.setTextColor(Theme.TEXT2); lv.setTextSize(9.5f); lv.setTypeface(Theme.font());
                lv.setGravity(Gravity.CENTER);
                cell.addView(lv);
            }
            cell.setPadding((int) (2 * d), (int) (4 * d), (int) (2 * d), (int) (6 * d));
            cell.setOnTouchListener((v, e) -> {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { fl.setPressedLook(true); return true; }
                if (e.getAction() == android.view.MotionEvent.ACTION_CANCEL) { fl.setPressedLook(false); return true; }
                if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
                    fl.setPressedLook(false);
                    if (e.getX() >= 0 && e.getY() >= 0 && e.getX() <= v.getWidth() && e.getY() <= v.getHeight()) { Sfx.tap(this); slotMenu(slot, fromStatus); }
                }
                return true;
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        return grid;
    }

    private void slotMenu(int slot, boolean fromStatus) {
        Game st = backupAt(slot);
        boolean pet = game.hasPet() && game.dead == 0;
        Runnable after = () -> { if (fromStatus && game.hasPet() && game.dead == 0) showStatus(); };
        if (st == null) {
            if (!pet) { say("No tienes Digimon para guardar", false); return; }
            pickMenu("💾 Disquete " + (slot + 1), 0, new Object[][]{
                    {"status", "Guardar a " + Data.name(game.id), "Queda a salvo tal cual y empiezas con un huevo nuevo", 0, (Runnable) () -> { if (fromStatus) closeOverlay(); backup(slot, null); }},
            });
            return;
        }
        int target = pet ? Game.jogressTarget(game.id, st.id) : -1;
        java.util.List<Object[]> o = new java.util.ArrayList<>();
        o.add(new Object[]{"status", "Sacar a " + Data.name(st.id), "Nv " + st.level + (pet ? "  ·  " + Data.name(game.id) + " se guarda en su lugar" : ""), 0,
                (Runnable) () -> { if (fromStatus) closeOverlay(); backup(slot, st); after.run(); }});
        if (target >= 0)
            o.add(new Object[]{"battle", "Jogress → " + Data.name(target), Data.name(game.id) + " + " + Data.name(st.id) + " se unen en uno", 0,
                    (Runnable) () -> jogressBackup(slot, st, target, fromStatus)});
        pickMenu("💾 Disquete " + (slot + 1) + " · " + Data.name(st.id), 0, o.toArray(new Object[0][]));
    }

    /** Jogress con el Digimon de un disquete: los dos se vuelven uno y el disquete queda vacio. */
    private void jogressBackup(int slot, Game st, int target, boolean fromStatus) {
        new AlertDialog.Builder(this).setTitle("¿Hacer Jogress?")
                .setMessage(Data.name(game.id) + " + " + Data.name(st.id) + "  →  " + Data.name(target) + "\n\nLos dos se unirán en " + Data.name(target) + " y el disquete " + (slot + 1) + " quedará vacío. No se puede deshacer.")
                .setPositiveButton("¡Jogress!", (dl, w) -> {
                    Social.add(this, "lvlPast", st.level);                  // su nivel sigue contando para tu cuenta
                    prefs.edit().remove(Game.BK_KEYS[slot]).apply();
                    game.pendingEvolution = target;
                    game.lastWasArmor = false;
                    game.save(this);
                    if (fromStatus) closeOverlay();
                    buildMoreList();
                    select(0);
                    showEvolution("¡Jogress!");
                })
                .setNegativeButton("No", null).show();
    }

    // ================================================================== COMBATE ONLINE (codigo de 6 digitos)

    String server() { return prefs.getString("server", Online.DEFAULT_SERVER); }
    private boolean onlineWaiting;

    /** Panel de espera con el codigo en grande. */
    private TextView onlinePanel(String head, String big, String foot) {
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER);
        l.setBackground(round(CARD, 26));
        TextView h = title(head);
        h.setGravity(Gravity.CENTER);
        l.addView(h);
        TextView code = new TextView(this);
        code.setText(big);
        code.setTextColor(ACCENT);
        code.setTextSize(44);
        code.setLetterSpacing(0.2f);
        code.setTypeface(Theme.font());
        code.setGravity(Gravity.CENTER);
        l.addView(code);
        TextView f = note(foot);
        f.setGravity(Gravity.CENTER);
        l.addView(f);
        l.addView(button("Cancelar", 0xFF8A2B2B, v -> { onlineWaiting = false; closeOverlay(); }));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.setMargins((int) (20 * d), 0, (int) (20 * d), 0);
        openOverlay(l, lp, false);
        overlay.setBackgroundColor(0xCC000000);
        return f;
    }

    /** Si alguien espera el codigo de la sala (un reto del grupo), se le pasa aqui. */
    java.util.function.Consumer<String> roomCodeListener;
    String challengeTarget;

    void onlineHost(String mode) {
        TextView foot = onlinePanel("Creando sala…", "······", "Conectando con el servidor");
        onlineWaiting = true;
        try {
            JSONObject body = new JSONObject().put("pet", Online.pet(game)).put("mode", mode);
            Online.call(server(), "POST", "/api/room", body, (ok, err) -> {
                if (!onlineWaiting) return;
                if (err != null) { closeOverlay(); onlineWaiting = false; say(err, false); return; }
                String code = ok.optString("code");
                foot.setText("Esperando a tu amigo…");
                if (roomCodeListener != null) {
                    roomCodeListener.accept(code); roomCodeListener = null;
                    onlinePanel("Retando a " + challengeTarget, "⚔", "Le ha salido tu reto arriba en la pantalla.\nEsperando a que acepte…");
                } else onlinePanel("Pásale este código", code.substring(0, 3) + " " + code.substring(3), "Tu amigo elige «Unirme con un código» y lo escribe.\nEsperando…");
                onlineWaiting = true;
                pollHost(code);
            });
        } catch (Exception ignored) { }
    }

    private void pollHost(String code) {
        if (!onlineWaiting) return;
        Online.call(server(), "GET", "/api/room/" + code, null, (ok, err) -> {
            if (!onlineWaiting) return;
            if (err != null && err.contains("caducado")) { onlineWaiting = false; closeOverlay(); say("La sala ha caducado", false); return; }
            if (ok != null && ok.optBoolean("declined")) { onlineWaiting = false; closeOverlay(); say((challengeTarget != null ? challengeTarget : "Tu amigo") + " ha rechazado el reto", false); return; }
            JSONObject g = ok != null ? ok.optJSONObject("guest") : null;
            if (g == null) { handler.postDelayed(() -> pollHost(code), 1500); return; }
            // si sois pareja de Jogress, primero se pregunta a los dos
            if (Game.jogressTarget(game.id, g.optInt("id", -1)) >= 0) { jogressAsk(code, "host", g); return; }
            hostBattle(code, g);
        });
    }

    /** El anfitrion decide el resultado del combate con las mismas reglas que un combate normal. */
    private void hostBattle(String code, JSONObject g) {
        onlineWaiting = true;
        {
            int gid = g.optInt("id"), glv = g.optInt("level", 1);
            int chance = Game.withBoost(Game.winChance(game.id, game.strength, game.level, game.training, game.sick != 0,
                    gid, g.optInt("strength", 2), glv, g.optInt("sick") != 0 ? -20 : 0), game.trainBoost);
            boolean hostWins = rnd.nextInt(100) < chance;
            long seed = rnd.nextInt(Integer.MAX_VALUE);
            try {
                JSONObject res = new JSONObject().put("hostWins", hostWins).put("seed", seed);
                Online.call(server(), "POST", "/api/result", new JSONObject().put("code", code).put("result", res), (ok2, err2) -> {
                    if (!onlineWaiting) return;
                    onlineWaiting = false;
                    if (err2 != null) { closeOverlay(); say(err2, false); return; }
                    playOnline(gid, glv, hostWins, seed, false, g.optString("name"));
                });
            } catch (Exception ignored) { }
        }
    }

    /** Si alguno dice que no al Jogress, se pelea normal. */
    private void continueBattle(String code, String role, JSONObject partner) {
        if (role.equals("host")) hostBattle(code, partner);
        else {
            onlinePanel("Combate", "⚔", "Esperando el combate…");
            onlineWaiting = true;
            pollGuest(code, partner);
        }
    }

    void onlineJoin() {
        android.widget.EditText in = new android.widget.EditText(this);
        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        in.setHint("123456");
        in.setTextSize(28);
        in.setGravity(Gravity.CENTER);
        new AlertDialog.Builder(this).setTitle("Código de la sala").setView(in)
                .setPositiveButton("Unirme", (dl, w) -> onlineJoinCode(in.getText().toString().trim()))
                .setNegativeButton("Cancelar", null).show();
    }

    /** Entrar en una sala con su codigo (desde el dialogo o aceptando un reto del grupo). */
    void onlineJoinCode(String code) {
                    if (code.length() != 6) { say("El código tiene 6 números", false); return; }
                    onlinePanel("Uniéndome…", code.substring(0, 3) + " " + code.substring(3), "Conectando con la sala");
                    onlineWaiting = true;
                    try {
                        Online.call(server(), "POST", "/api/join", new JSONObject().put("code", code).put("pet", Online.pet(game)), (ok, err) -> {
                            if (!onlineWaiting) return;
                            if (err != null) { onlineWaiting = false; closeOverlay(); say(err, false); return; }
                            JSONObject host = ok.optJSONObject("host");
                            if (host != null && Game.jogressTarget(game.id, host.optInt("id", -1)) >= 0) jogressAsk(code, "guest", host);
                            else pollGuest(code, host);
                        });
                    } catch (Exception ignored) { }
    }

    private void pollGuest(String code, JSONObject host) {
        if (!onlineWaiting || host == null) return;
        Online.call(server(), "GET", "/api/room/" + code, null, (ok, err) -> {
            if (!onlineWaiting) return;
            JSONObject r = ok != null ? ok.optJSONObject("result") : null;
            if (r == null) {
                if (err != null && err.contains("caducado")) { onlineWaiting = false; closeOverlay(); say("La sala ha caducado", false); return; }
                handler.postDelayed(() -> pollGuest(code, host), 1200);
                return;
            }
            onlineWaiting = false;
            playOnline(host.optInt("id"), host.optInt("level", 1), !r.optBoolean("hostWins"), r.optLong("seed"), true, host.optString("name"));
        });
    }

    // ---- Jogress online: los dos tienen que aceptar y formar pareja

    private void jogressAccept(String code, String role, boolean yes) {
        try { Online.call(server(), "POST", "/api/accept", new JSONObject().put("code", code).put("role", role).put("accept", yes), (ok, err) -> { }); }
        catch (Exception ignored) { }
    }

    private void jogressAsk(String code, String role, JSONObject partner) {
        onlineWaiting = false;
        closeOverlay();
        int pid = partner != null ? partner.optInt("id", -1) : -1;
        int target = Game.jogressTarget(game.id, pid);
        markSeen(pid);
        if (target < 0) { jogressAccept(code, role, false); continueBattle(code, role, partner); return; }
        new AlertDialog.Builder(this).setTitle("¡Podéis hacer Jogress!")
                .setMessage(Data.name(game.id) + " + " + Data.name(pid) + "  →  " + Data.name(target) + "\n\n¿Quieres hacer Jogress? Los dos os convertiréis en " + Data.name(target) + " (si tu amigo también acepta).\nSi no, peleáis normal.")
                .setCancelable(false)
                .setPositiveButton("Sí, Jogress", (dl, w) -> {
                    jogressAccept(code, role, true);
                    onlinePanel("Jogress", "✓", "Esperando a que tu amigo acepte…");
                    onlineWaiting = true;
                    pollAccept(code, role, target, partner);
                })
                .setNegativeButton("No, pelear", (dl, w) -> { jogressAccept(code, role, false); continueBattle(code, role, partner); })
                .show();
    }

    private void pollAccept(String code, String role, int target, JSONObject partner) {
        if (!onlineWaiting) return;
        Online.call(server(), "GET", "/api/room/" + code, null, (ok, err) -> {
            if (!onlineWaiting) return;
            JSONObject acc = ok != null ? ok.optJSONObject("accept") : null;
            String other = role.equals("host") ? "guest" : "host";
            if (acc != null && acc.has(other)) {
                onlineWaiting = false;
                closeOverlay();
                if (!acc.optBoolean(other)) { say("Tu amigo prefiere pelear", false); continueBattle(code, role, partner); return; }
                game.pendingEvolution = target;
                game.lastWasArmor = false;
                game.save(this);
                showEvolution("¡Jogress!");
                return;
            }
            if (err != null && err.contains("caducado")) { onlineWaiting = false; closeOverlay(); say("La sala ha caducado", false); return; }
            handler.postDelayed(() -> pollAccept(code, role, target, partner), 1200);
        });
    }

    private void playOnline(int enemy, int level, boolean win, long seed, boolean guest, String name) {
        closeOverlay();
        markSeen(enemy);
        game.battleResult(enemy, level, 0, false, win);
        String r1 = game.lastLevelUp ? "¡Sube a nivel " + game.level + "!" : "+" + game.lastXp + " exp";
        String r2 = win ? (game.rollDigimental(10) >= 0 ? "¡Has conseguido un Digimental!" : "¡Victoria online!") : (game.sick != 0 ? "Se ha puesto enfermo" : "Combate online");
        r2 += "  ·  +" + Social.battleCoins(this, game, enemy, win) + " 🪙";
        Social.onBattle(this, win);
        game.save(this);
        android.graphics.Bitmap bg = Data.battleBg(this, (int) (seed % Math.max(1, Data.battleBgCount(this))));
        BattleView bv = new BattleView(this, game.id, enemy, win, bg, "🌐 VS " + Data.name(enemy), seed, guest);
        bv.setLevels(game.level, level);
        bv.setResultText(r1, r2);
        openOverlay(bv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
        bv.setListener(this::closeOverlay);
    }

    private void showEvolution(String title) {
        int from = game.id, to = game.pendingEvolution;
        FxView fx = new FxView(this, FxView.EVOLVE, from, to, 0, title);
        openOverlay(fx, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
        Sfx.evolve(this); Fx.large(this);
        fx.setListener(() -> { game.applyEvolution(); game.lastWasArmor = false; game.save(this); closeOverlay(); refresh(); Social.onEvolved(this, from, to, title); });
    }

    private void showEggPicker() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = column();
        l.setBackground(round(BG, 0));
        l.addView(title(game.dead != 0 ? Data.name(game.id) + " se ha ido… Elige otro huevo" : "Elige tu huevo"));
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(5);
        for (int i = 0; i < Data.eggs.length; i++) {
            final int egg = i, baby = Data.eggs[i];
            ImageView iv = new ImageView(this);
            android.graphics.Bitmap b = Data.item(this, String.format("egg_%02d", i));
            if (b != null) iv.setImageDrawable(Data.crisp(this, b));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setPadding((int) (10 * d), (int) (10 * d), (int) (10 * d), (int) (10 * d));
            iv.setBackground(round(CARD, 16));
            iv.setOnClickListener(v -> {
                Sfx.ok(this);
                Social.retirePet(this, game);
                Social.add(this, "eggs", 1);
                game.newEgg(baby);
                game.save(this);
                closeOverlay();
                FxView fx = new FxView(this, FxView.HATCH, -1, baby, egg, "");
                openOverlay(fx, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
                fx.setListener(() -> { closeOverlay(); refresh(); });
            });
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = (int) (60 * d); gp.height = (int) (70 * d);
            gp.setMargins((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
            grid.addView(iv, gp);
        }
        l.addView(grid);
        l.addView(note("Cada huevo esconde un Digimon bebé. ¡Cuídalo bien para que evolucione en algo fuerte!"));
        sv.addView(l);
        openOverlay(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
    }

    void openOverlay(View v, FrameLayout.LayoutParams lp, boolean dim) {
        overlayBusy = true;
        overlay.removeAllViews();
        overlay.setBackgroundColor(dim ? 0xAA000000 : 0x00000000);
        overlay.addView(v, lp);
        overlay.setVisibility(View.VISIBLE);
        overlay.setAlpha(0f);
        overlay.animate().alpha(1f).setDuration(200).start();
        overlay.setOnClickListener(dim ? (x -> closeOverlay()) : null);
    }

    void closeOverlay() {
        if (talesLandscape) talesOrientation(false);
        overlay.removeAllViews();
        overlay.setVisibility(View.GONE);
        overlayBusy = false;
    }

    // ================================================================== MAPA

    private WorldMapView worldMap;

    private View buildMap() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = column();
        l.addView(title("Mapa"));
        worldMap = new WorldMapView(this);
        worldMap.sel = game.areaCur;
        worldMap.onNode = i -> { Sfx.tab(this); showMapInfo(i); };
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.setMargins((int) (4 * d), 0, (int) (4 * d), (int) (8 * d));
        l.addView(worldMap, ml);
        mapList = new LinearLayout(this);
        mapList.setOrientation(LinearLayout.VERTICAL);
        l.addView(mapList);
        l.addView(note("Pellizca para acercar o alejar, arrastra para moverte y toca dos veces para cambiar el zoom. Toca un punto para ver la zona: gana 3 combates y aparecerá el jefe; si lo vences, se abre la siguiente. Toca a los Digimon de tus amigos para saludarlos."));
        sv.addView(l);
        return sv;
    }

    /** Al entrar en el Mapa: ficha de la zona actual y los amigos (con su Digimon) en la zona por la que van. */
    private void buildMapList() {
        if (worldMap == null) return;
        worldMap.sel = Math.min(game.areaCur, Data.areas.size() - 1);
        worldMap.focusOn(worldMap.sel, 2.0f);                             // se abre ampliado en tu nivel
        showMapInfo(worldMap.sel);
        if (!Cloud.on(this)) return;
        Social.call(this, "GET", "/api/social/friends", null, (ok, err) -> {
            org.json.JSONArray fr = ok != null ? ok.optJSONArray("friends") : null;
            if (fr == null) return;
            worldMap.friends.clear();
            for (int i = 0; i < fr.length(); i++) {
                org.json.JSONObject o = fr.optJSONObject(i);
                if (o == null || o.isNull("digi") || o.isNull("area")) continue;
                WorldMapView.Friend f = new WorldMapView.Friend();
                f.name = o.optString("name"); f.digi = o.optInt("digi", -1); f.area = o.optInt("area", -1);
                if (f.digi >= 0 && f.area >= 0) worldMap.friends.add(f);
            }
            showMapInfo(worldMap.sel);
        });
    }

    /** Ficha de la zona tocada: nombre, jefe, como vas y el boton de ir o pelear. */
    private void showMapInfo(int i) {
        if (mapList == null || i < 0 || i >= Data.areas.size()) return;
        mapList.removeAllViews();
        Data.Area a = Data.areas.get(i);
        boolean here = i == game.areaCur, open = i <= game.areaUnlocked, done = i < game.areaUnlocked;
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (12 * d));
        GradientDrawable bg = round(CARD, 18);
        if (here) bg.setStroke((int) (2 * d), ACCENT);
        card.setBackground(bg);
        ImageView boss = new ImageView(this);
        android.graphics.Bitmap bb = Data.icon(this, a.boss);
        if (bb != null) boss.setImageDrawable(Data.crisp(this, bb));
        if (!open) boss.setAlpha(0.3f);
        card.addView(boss, new LinearLayout.LayoutParams((int) (54 * d), (int) (54 * d)));
        StringBuilder who = new StringBuilder();
        for (WorldMapView.Friend f : worldMap.friends) if (f.area == i) who.append(who.length() == 0 ? "" : ", ").append(f.name);
        TextView tx = new TextView(this);
        tx.setText((i + 1) + ". " + a.name + "\nJefe: " + Data.name(a.boss)
                + "\n" + (here ? "Estás aquí  ·  " + game.areaWins + "/3 victorias" : done ? "★ Superada" : open ? "Abierta" : "🔒 Aún no has llegado")
                + (who.length() > 0 ? "\nAquí: " + who : ""));
        tx.setTextColor(open ? Theme.TEXT : TEXT2);
        tx.setTextSize(14);
        tx.setPadding((int) (12 * d), 0, (int) (8 * d), 0);
        card.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        mapList.addView(card, wrap());
        if (!open) return;
        final int idx = i;
        mapList.addView(button(here ? "⚔ Pelear aquí" : "➤ Llevar a mi Digimon aquí", here ? 0xFFB5751B : Theme.BTN, v -> {
            if (idx == game.areaCur) { select(0); startBattleChecked(); return; }
            game.areaCur = idx; game.areaWins = 0; game.save(this);
            Sfx.ok(this);
            worldMap.sel = idx;
            worldMap.focusOn(idx, 2.0f);
            showMapInfo(idx);
        }), wrap());
    }

    private void startBattleChecked() {
        if (!alive()) return;
        if (game.isAsleep()) { say("Está durmiendo: enciende la luz para despertarlo", false); return; }
        if (!game.canBattle()) { say("Aún es muy pequeño para pelear", false); return; }
        if (game.sick != 0) { say("Está enfermo: cúralo primero", false); return; }
        startBattle(true);
    }

    // ================================================================== GUIA

    private View buildGuide() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = column();
        l.addView(title("Guía de evoluciones"));
        Switch f = new Switch(this);
        f.setText("Solo mi Digimon (y su línea)");
        f.setTextColor(Theme.TEXT);
        f.setChecked(true);
        f.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));
        f.setBackground(round(CARD, 14));
        f.setOnCheckedChangeListener((b, on) -> { guideFilter = on; guideFocus = -1; buildGuideList(); });
        l.addView(f, wrap());
        guideList = new LinearLayout(this);
        guideList.setOrientation(LinearLayout.VERTICAL);
        l.addView(guideList);
        sv.addView(l);
        return sv;
    }

    private void buildGuideList() {
        if (guideList == null) return;
        guideList.removeAllViews();
        int me = game.hasPet() ? game.id : -1;
        if (guideFilter || guideFocus >= 0) {
            int id = guideFocus >= 0 ? guideFocus : me;
            Data.Digi g = Data.digi(id);
            if (g == null) { guideList.addView(note("Elige un huevo o quita el filtro para ver todos.")); return; }
            if (guideFocus >= 0 && guideFocus != me && me >= 0) guideList.addView(button("← Volver a mi Digimon", Theme.BTN, v -> { guideFocus = -1; buildGuideList(); }));
            guideList.addView(digiRow(g, Data.STAGES[Math.min(g.stage, 6)] + (g.attr.isEmpty() ? "" : " · " + g.attr) + (id == me ? "  (el tuyo)" : ""), true));
            String desc = Data.desc(this, id);
            boolean known = gotSet().contains(id) || seenSet().contains(id) || id == me;
            if (!desc.isEmpty()) {
                TextView dv = new TextView(this);
                dv.setText(known ? desc : "??? Aún no lo has visto. Encuéntralo en combate o consíguelo para leer su historia.");
                dv.setTextColor(known ? 0xFFE4ECFF : TEXT2);
                dv.setTextSize(14);
                dv.setLineSpacing(3 * d, 1f);
                dv.setTypeface(Theme.font());
                dv.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
                GradientDrawable bg = round(Theme.DARK, 14);
                bg.setStroke((int) (2 * d), 0xFF26324D);
                dv.setBackground(bg);
                dv.setLayoutParams(wrap());
                guideList.addView(dv);
            }
            guideList.addView(section("Viene de"));
            if (g.from.isEmpty()) guideList.addView(note(g.stage == 0 ? "Sale de un huevo." : "—"));
            for (int f : g.from) {
                Data.Digi p = Data.digi(f);
                if (p == null) continue;
                String cond = "";
                for (Data.Evo e : p.evo) if (e.to == id) cond = e.text;
                guideList.addView(digiRow(p, cond, false));
            }
            for (Data.Digi p : Data.digis)                                  // los que se transforman en este al morir
                if (p.deathEvo == id) guideList.addView(digiRow(p, "Al morir: " + Game.DEATH_EVO_CHANCE + "% de probabilidad de transformarse en vez de morir", false));
            for (int[] j : Data.jogress) {
                if (j[0] != id && j[1] != id) continue;
                int mate = j[0] == id ? j[1] : j[0];
                Data.Digi m = Data.digi(mate), r = Data.digi(j[2]);
                if (m == null || r == null) continue;
                guideList.addView(section("Jogress (con un amigo online o con un disquete de backup)"));
                guideList.addView(digiRow(r, "Con " + m.name + " de un amigo o de tu backup", false));
            }
            if (g.deathEvo >= 0 && Data.digi(g.deathEvo) != null) {
                guideList.addView(section("Si muere (" + Game.DEATH_EVO_CHANCE + "%)"));
                guideList.addView(digiRow(Data.digi(g.deathEvo), "Cuando muere, hay un " + Game.DEATH_EVO_CHANCE + "% de probabilidad de que se transforme en este en vez de morir", false));
            }
            guideList.addView(section("Evoluciona a"));
            if (g.evo.isEmpty()) guideList.addView(note("Es su forma final."));
            // con los datos de ahora, a cual digievolucionaria tu Digimon (resaltado en azul)
            int next = (id == me && game.dead == 0 && easy(this)) ? game.evolutionCandidate() : -1;
            if (id == me && !g.evo.isEmpty() && easy(this))
                guideList.addView(note(next >= 0 ? "En azul: a lo que digievolucionaría ahora mismo con sus errores, entrenos y combates actuales." : "Ahora mismo no cumple ninguna condición: seguirá igual si no cambia nada."));
            for (Data.Evo e : g.evo) {
                Data.Digi n = Data.digi(e.to);
                if (n == null) continue;
                String falta = (id == me && game.dead == 0 && easy(this)) ? game.missing(e) : "";
                String extra = id == me && game.dead == 0 && easy(this) ? (falta.isEmpty() ? "\n✓ Lo cumple" : "\nTe falta: " + falta) : "";
                View row = digiRow(n, (e.to == next ? "▶ AHORA: " : "") + e.text + extra, false);
                if (e.to == next) {
                    GradientDrawable hl = round(0xFF123A7A, 14);
                    hl.setStroke((int) (3 * d), 0xFF3D9BFF);
                    row.setBackground(hl);
                }
                guideList.addView(row);
            }
        } else {
            for (int st = 0; st <= 6; st++) {
                boolean head = false;
                for (Data.Digi g : Data.digis) {
                    if (g.stage != st) continue;
                    if (!head) { guideList.addView(section(Data.STAGES[st])); head = true; }
                    guideList.addView(digiRow(g, g.evo.isEmpty() ? "Forma final" : g.evo.size() + " evoluciones", false));
                }
            }
        }
    }

    private View digiRow(Data.Digi g, String sub, boolean big) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
        r.setBackground(round(big ? 0xFF24456B : CARD, 14));
        ImageView iv = new ImageView(this);
        android.graphics.Bitmap b = Data.icon(this, g.id);
        boolean known = gotSet().contains(g.id) || seenSet().contains(g.id);
        if (b != null) iv.setImageDrawable(Data.crisp(this, b));
        if (!known) iv.setColorFilter(0xFF000000);       // silueta si aun no lo has visto
        int sz = (int) ((big ? 90 : 52) * d);
        r.addView(iv, new LinearLayout.LayoutParams(sz, sz));
        TextView t = new TextView(this);
        String tn = Game.TIER_NAME[Game.tier(g.id)];
        t.setText(g.name + "  ·  ⚡" + Game.power(g.id, 1) + "–" + Game.power(g.id, 99) + (tn.isEmpty() ? "" : " " + tn) + "\n" + sub);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(big ? 17 : 14);
        t.setPadding((int) (12 * d), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.setOnClickListener(v -> { guideFocus = g.id; buildGuideList(); });
        r.setLayoutParams(wrap());
        return r;
    }

    // ================================================================== MAS (Digimentales, Library, Backup, fondo, ajustes)

    private View buildMore() {
        ScrollView sv = new ScrollView(this);
        moreList = column();
        sv.addView(moreList);
        return sv;
    }

    /** El modo Facil solo existe para la cuenta Sky; el resto juega siempre en Normal. */
    static boolean easyAllowed(Context c) { return true; }                // la dificultad la puede elegir cualquiera
    static boolean easy(Context c) { return easyAllowed(c) && "facil".equals(Game.prefs(c).getString("difficulty", "normal")); }

    interface OnPick { void picked(int which); }

    /** Desplegable con el estilo del tema. */
    private View dropdown(String[] items, int sel, OnPick cb) {
        android.widget.Spinner sp = new android.widget.Spinner(this, android.widget.Spinner.MODE_DROPDOWN);
        android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent);
                t.setTextColor(Theme.TEXT); t.setTextSize(15); t.setTypeface(Theme.font());
                t.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
                return t;
            }
            @Override public View getDropDownView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(pos, cv, parent);
                t.setTextColor(Theme.TEXT); t.setBackgroundColor(Theme.CARD);
                t.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
                return t;
            }
        };
        sp.setAdapter(ad);
        sp.setSelection(Math.max(0, sel), false);
        sp.setBackground(round(CARD, 14));
        sp.setPopupBackgroundDrawable(round(CARD, 14));
        sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            int cur = Math.max(0, sel);     // solo cuenta si cambia de verdad (antes se tragaba el primer cambio y no se guardaba)
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                if (pos == cur) return;
                cur = pos;
                Sfx.tab(MainActivity.this); cb.picked(pos);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        return sp;
    }

    /** Muestras de los temas (fondo con su borde y una letra) + "Personalizado". */
    private View themePicker() {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        String cur = prefs.getString("theme", "Noche");
        java.util.List<String[]> all = new java.util.ArrayList<>(java.util.Arrays.asList(Theme.PRESETS));
        int[] cust = {prefs.getInt("th_bg", 0xFF101828), prefs.getInt("th_border", 0xFF7FE3B0), 0};
        cust[2] = Theme.autoText(cust[0]);
        all.add(new String[]{"Personalizado", String.format("#%06X", cust[0] & 0xFFFFFF), String.format("#%06X", cust[1] & 0xFFFFFF), String.format("#%06X", cust[2] & 0xFFFFFF)});
        for (String[] t : all) {
            int bg = Color.parseColor(t[1]), br = Color.parseColor(t[2]), tx = Color.parseColor(t[3]);
            TextView sw = new TextView(this);
            sw.setText(t[0].equals("Personalizado") ? "✎\nPerso-\nnalizado" : "Aa\n" + t[0]);
            sw.setGravity(Gravity.CENTER);
            sw.setTextColor(tx); sw.setTextSize(12); sw.setTypeface(Theme.font());
            Theme.Box bx = new Theme.Box(Theme.mix(bg, br, 0.08f), d, false);
            bx.setStroke(1, t[0].equals(cur) ? Theme.light(br, 0.4f) : br);
            sw.setBackground(bx);
            if (t[0].equals(cur)) sw.setElevation(6 * d);
            sw.setOnClickListener(v -> {
                Sfx.tab(this);
                if (t[0].equals("Personalizado")) { customTheme(); return; }
                prefs.edit().putString("theme", t[0]).apply();
                recreate();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (74 * d), (int) (74 * d));
            lp.setMargins((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (8 * d));
            row.addView(sw, lp);
        }
        hs.addView(row);
        return hs;
    }

    /**
     * Tema personalizado: eliges el fondo y el borde por separado (cualquier combinacion) de una paleta, y si quieres
     * los afinas con tono y luz. Las letras salen solas: blancas sobre fondo oscuro y negras sobre fondo claro.
     */
    private void customTheme() {
        int[] col = {prefs.getInt("th_bg", 0xFF101828), prefs.getInt("th_border", 0xFF7FE3B0)};
        String[] names = {"Fondo", "Borde"};
        int[][] pals = {Theme.BG_PALETTE, Theme.BORDER_PALETTE};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (18 * d), (int) (10 * d), (int) (18 * d), 0);
        TextView prev = new TextView(this);
        prev.setGravity(Gravity.CENTER);
        prev.setTextSize(16); prev.setTypeface(Theme.font());
        prev.setText("Así se verá Sky-Mon");
        java.util.List<Runnable> marks = new java.util.ArrayList<>();
        Runnable paint = () -> {
            Theme.Box bx = new Theme.Box(Theme.mix(col[0], col[1], 0.1f), d, false);
            bx.setStroke(1, col[1]);
            prev.setBackground(bx);
            prev.setTextColor(Theme.autoText(col[0]));
            for (Runnable r : marks) r.run();
        };
        box.addView(prev, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (64 * d)));
        for (int k = 0; k < 2; k++) {
            final int kk = k;
            TextView lab = new TextView(this);
            lab.setText(names[k]); lab.setTypeface(Theme.font()); lab.setTextSize(15); lab.setPadding(0, (int) (14 * d), 0, (int) (4 * d));
            box.addView(lab);
            android.widget.SeekBar hue = new android.widget.SeekBar(this), lum = new android.widget.SeekBar(this);
            boolean[] syncing = {false};
            // muestras: tocas una y se usa tal cual
            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(8);
            for (int c0 : pals[k]) {
                View sw = new View(this);
                Runnable mark = () -> {
                    GradientDrawable g = new GradientDrawable();
                    g.setColor(c0);
                    boolean sel = (col[kk] | 0xFF000000) == (c0 | 0xFF000000);
                    g.setStroke((int) ((sel ? 3 : 1) * d), sel ? (Theme.isLight(c0) ? 0xFF16161E : Color.WHITE) : 0x55888888);
                    sw.setBackground(g);
                };
                marks.add(mark);
                sw.setOnClickListener(v -> {
                    Sfx.tab(this);
                    col[kk] = c0;
                    float[] hl = Theme.toHsl(c0);
                    syncing[0] = true; hue.setProgress((int) hl[0]); lum.setProgress((int) (hl[1] * 100)); syncing[0] = false;
                    paint.run();
                });
                GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
                gp.width = (int) (30 * d); gp.height = (int) (30 * d);
                gp.setMargins((int) (3 * d), (int) (3 * d), (int) (3 * d), (int) (3 * d));
                grid.addView(sw, gp);
            }
            box.addView(grid);
            // ajuste fino: tono y luz
            float[] hl = Theme.toHsl(col[k]);
            hue.setMax(360); hue.setProgress((int) hl[0]);
            lum.setMax(100); lum.setProgress((int) (hl[1] * 100));
            GradientDrawable rainbow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000});
            rainbow.setCornerRadius(6 * d);
            hue.setProgressDrawable(rainbow);
            android.widget.SeekBar.OnSeekBarChangeListener ch = new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar s, int v, boolean u) {
                    GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                            new int[]{0xFF000000, Theme.hsl(hue.getProgress() % 360, 0.5f), 0xFFFFFFFF});
                    g.setCornerRadius(6 * d);
                    lum.setProgressDrawable(g);
                    if (syncing[0]) return;
                    col[kk] = Theme.hsl(hue.getProgress() % 360, lum.getProgress() / 100f);
                    paint.run();
                }
                @Override public void onStartTrackingTouch(android.widget.SeekBar s) { }
                @Override public void onStopTrackingTouch(android.widget.SeekBar s) { }
            };
            hue.setOnSeekBarChangeListener(ch); lum.setOnSeekBarChangeListener(ch);
            GradientDrawable g0 = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF000000, Theme.hsl(hl[0], 0.5f), 0xFFFFFFFF});
            g0.setCornerRadius(6 * d);
            lum.setProgressDrawable(g0);
            box.addView(note("Afinar: tono")); box.addView(hue);
            box.addView(note("Afinar: luz")); box.addView(lum);
        }
        box.addView(note("Las letras se ponen solas: blancas si el fondo es oscuro y negras si es claro."));
        paint.run();
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle("Tema personalizado").setView(sv)
                .setPositiveButton("Usar", (dl, w) -> {
                    prefs.edit().putString("theme", "Personalizado").putInt("th_bg", col[0]).putInt("th_border", col[1]).apply();
                    recreate();
                }).setNegativeButton("Cancelar", null).show();
    }

    /** Seccion plegable de "Más": la cabecera abre/cierra y se recuerda abierta o cerrada. */
    private LinearLayout fold(LinearLayout root, String name, String key, boolean openByDefault) {
        boolean[] open = {prefs.getBoolean("fold_" + key, openByDefault)};
        TextView head = section((open[0] ? "▾  " : "▸  ") + name);
        head.setBackground(round(CARD, 14));
        head.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setVisibility(open[0] ? View.VISIBLE : View.GONE);
        head.setOnClickListener(v -> {
            open[0] = !open[0];
            if (open[0]) Sfx.open(this); else Sfx.close(this);
            prefs.edit().putBoolean("fold_" + key, open[0]).apply();
            head.setText((open[0] ? "▾  " : "▸  ") + name);
            box.setVisibility(open[0] ? View.VISIBLE : View.GONE);
            if (open[0]) { box.setAlpha(0f); box.setTranslationY(-8 * d); box.animate().alpha(1f).translationY(0).setDuration(200).start(); }
        });
        LinearLayout.LayoutParams lp = wrap();
        lp.topMargin = (int) (10 * d);
        root.addView(head, lp);
        root.addView(box);
        return box;
    }

    interface OnToggle { void changed(boolean on); }

    private Switch toggle(String text, String key, boolean def, OnToggle cb) {
        Switch sw = new Switch(this);
        sw.setText(text);
        sw.setTextColor(Theme.TEXT);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        sw.setBackground(round(CARD, 14));
        sw.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean(key, on).commit(); if (cb != null) cb.changed(on); });   // commit: se escribe ya en disco
        return sw;
    }

    private void buildMoreList() {
        LinearLayout root = moreList, l = moreList;
        root.removeAllViews();
        l.addView(title("Más"));
        l.addView(button("🛒 Tienda · 🪙 " + Social.coins(this), 0xFFD03A78, v -> { Sfx.tab(this); select(6); }));
        // Digimentales y armor
        l = fold(root, "💎 Digimentales", "dm", true);
        GridLayout dg = new GridLayout(this);
        dg.setColumnCount(7);
        for (int i = 0; i < 14; i++) {
            ImageView iv = new ImageView(this);
            android.graphics.Bitmap b = Data.item(this, String.format("digimental_%02d", i));
            if (b != null) iv.setImageDrawable(Data.crisp(this, b));
            if ((game.digimentals & (1 << i)) == 0) iv.setAlpha(0.2f);
            final int mental = i;
            iv.setOnClickListener(v -> { Sfx.tap(this); showDigimental(mental); });
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = (int) (42 * d); gp.height = (int) (42 * d);
            gp.setMargins((int) (3 * d), (int) (3 * d), (int) (3 * d), (int) (3 * d));
            dg.addView(iv, gp);
        }
        l.addView(dg);
        int armor = game.hasPet() ? game.armorTarget() : -1;
        if (armor >= 0) l.addView(button("✨ Armor Digievolución → " + Data.name(armor), 0xFFB5751B, v -> {
            if (game.armorEvolve()) { select(0); showEvolution("¡Armor Digievolución!"); }
        }));
        else l.addView(note("Salen al ganar combates. Algunos Digimon los usan para la Armor Digievolución."));
        // Library
        Set<Integer> got = gotSet(), seen = seenSet();
        l = fold(root, "📖 Library  ·  " + got.size() + " / " + Data.digis.size(), "lib", false);
        l.addView(note("Vistos " + (seen.size() + got.size()) + "  ·  conseguidos " + got.size() + ". Toca uno para verlo en la Guía."));
        GridLayout lib = new GridLayout(this);
        lib.setColumnCount(6);
        for (Data.Digi g : Data.digis) {
            FrameLayout cell = new FrameLayout(this);
            cell.setBackground(round(got.contains(g.id) ? 0xFF24456B : CARD, 10));
            ImageView iv = new ImageView(this);
            android.graphics.Bitmap b = Data.icon(this, g.id);
            if (b != null) iv.setImageDrawable(Data.crisp(this, b));
            if (!got.contains(g.id) && !seen.contains(g.id)) iv.setColorFilter(0xFF000000);
            else if (!got.contains(g.id)) iv.setAlpha(0.55f);
            iv.setPadding((int) (6 * d), (int) (6 * d), (int) (6 * d), (int) (12 * d));
            cell.addView(iv);
            TextView n = new TextView(this);
            n.setText(String.format("%03d", g.id + 1));
            n.setTextColor(TEXT2);
            n.setTextSize(9);
            n.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            cell.addView(n, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            cell.setOnClickListener(v -> { guideFilter = true; guideFocus = g.id; buildGuideList(); select(2); });
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            gp.width = 0; gp.height = (int) (58 * d);                       // las 6 columnas se reparten el ancho (antes se salian por la derecha)
            gp.setMargins((int) (3 * d), (int) (3 * d), (int) (3 * d), (int) (3 * d));
            lib.addView(cell, gp);
        }
        l.addView(lib, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // Backup
        l = fold(root, "💾 Backups (8 disquetes)", "bk", true);
        l.addView(backupGrid(false));
        l.addView(note("Toca un disquete: guarda a tu Digimon (empiezas con un huevo) o sácalo (el que tenías se guarda en su lugar). Dorado = puede hacer Jogress con el tuyo."));
        // fondo de casa
        // ajustes
        l = fold(root, "⚙️ Ajustes", "aj", false);
        // ---- hora
        l.addView(section("Hora del juego: " + hhmm(Game.clockSec()) + (Game.clockOffset != 0 ? "  (móvil " + hhmm(Game.realClockSec()) + ")" : "")));
        l.addView(button("🕒 Modificar hora", 0xFF2E5B8A, v -> {
            int now = Game.clockSec();
            new android.app.TimePickerDialog(this, (tp, h, m) -> {
                int target = h * 3600 + m * 60;
                int off = target - (Game.realClockSec() / 60) * 60;
                off = ((off % 86400) + 86400) % 86400;
                if (off > 43200) off -= 86400;
                Game.clockOffset = off;
                prefs.edit().putInt("clockOffset", off).apply();
                game.save(this);
                buildMoreList();
                say("Hora del juego: " + hhmm(Game.clockSec()), true);
            }, now / 3600, (now / 60) % 60, true).show();
        }));
        if (Game.clockOffset != 0) l.addView(button("Usar la hora del móvil", Theme.BTN, v -> {
            Game.clockOffset = 0;
            prefs.edit().remove("clockOffset").apply();
            buildMoreList();
        }));
        int sst = Math.min(game.stage(), 6);
        l.addView(note(sst == 0 ? "Los Bebé I no duermen." : "En su etapa duerme de " + Game.SLEEP_HOUR[sst] + ":00 a " + Game.WAKE_HOUR[sst] + ":00 (hora del juego). Bebé II 21-8 · Infantil 21-8 · Adulto 22-8 · Perfecto 23-8 · Definitivo 1-8 · Super 1-8."));
        // ---- congelar
        l.addView(section("❄ Congelar"));
        boolean fz = game.frozen != 0;
        l.addView(button(fz ? "🔥 Descongelar (el tiempo vuelve a correr)" : "❄ Congelar (pausa el tiempo)", fz ? 0xFFB5751B : 0xFF2B7FB5, v -> {
            if (!game.hasPet() || game.dead != 0) { say("No hay Digimon", false); return; }
            game.catchUp();
            game.frozen = fz ? 0 : 1;
            game.lastRealMs = System.currentTimeMillis();
            game.save(this);
            Notifier.schedule(this, game);
            buildMoreList();
            say(fz ? "Descongelado" : "Congelado: no pasará hambre ni hará caca", true);
        }));
        l.addView(note("Mientras está congelado no pasa el tiempo: ni hambre, ni cacas, ni evolución, ni avisos."));
        // dificultad: en Facil se ven los errores de cuidado y a que va a digievolucionar
        if (easyAllowed(this)) {
            l.addView(section("🎚 Dificultad"));
            l.addView(dropdown(new String[]{"Normal", "Fácil (ves errores y a qué evoluciona)"}, easy(this) ? 1 : 0, w -> {
                prefs.edit().putString("difficulty", w == 1 ? "facil" : "normal").apply();
                refresh(); buildGuideList();
            }), wrap());
        }
        l.addView(section("🎨 Tema"));
        l.addView(note("Cambia el fondo, los bordes y las letras de toda la app."));
        l.addView(themePicker());
        l.addView(section("🖼 Marco"));
        l.addView(dropdown(Theme.FRAMES, java.util.Arrays.asList(Theme.FRAMES).indexOf(Theme.frame), w -> {
            prefs.edit().putString("frame", Theme.FRAMES[w]).apply();
            recreate();
        }), wrap());
        l.addView(note("Fondo de casa: desliza el dedo de lado a lado sobre la pantalla de tu Digimon."));
        Switch snd = new Switch(this);
        snd.setText("Sonidos 8 bits");
        snd.setTextColor(Theme.TEXT);
        snd.setChecked(prefs.getBoolean("sounds", true));
        snd.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        snd.setBackground(round(CARD, 14));
        snd.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("sounds", on).apply());
        l.addView(snd, wrap());
        l.addView(toggle("📳 Vibración", "vibration", true, on -> { if (on) Fx.medium(this); }), wrap());
        l.addView(toggle("Reducir temblor de pantalla", "reduceShake", false, null), wrap());
        l.addView(toggle("Reducir destellos (cambia el flash blanco por un tinte)", "reduceFlash", false, null), wrap());
        if (isOwner())                                       // solo para la cuenta de Aitor: el boton sale a la derecha de Jugar
            l.addView(toggle("⚔ Modo Tales", "tales", false, on -> moreList.post(() -> { rebuildNav(); buildMoreList(); })), wrap());
        l.addView(button("Servidor online: " + server().replace("https://", ""), Theme.BTN, v -> {
            android.widget.EditText in = new android.widget.EditText(this);
            in.setText(server());
            new AlertDialog.Builder(this).setTitle("Dirección del servidor de salas").setView(in)
                    .setPositiveButton("Guardar", (dl, w) -> { prefs.edit().putString("server", in.getText().toString().trim().replaceAll("/+$", "")).apply(); buildMoreList(); })
                    .setNeutralButton("Por defecto", (dl, w) -> { prefs.edit().remove("server").apply(); buildMoreList(); })
                    .setNegativeButton("Cancelar", null).show();
        }));
        l.addView(button("Probar conexión con el servidor", Theme.BTN, v ->
                Online.call(server(), "GET", "/api/ping", null, (ok, err) -> { select(0); say(err == null ? "Servidor online OK" : err, err == null); })));
        String vn = "";
        try { vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        l.addView(button("Buscar actualizaciones (tienes la " + vn + ")", 0xFF2E5B8A, v -> Updater.check(this, true)));
        l = fold(root, "👤 Cuenta", "cu", false);
        if (Cloud.on(this)) {
            l.addView(note("Conectado como " + Cloud.name(this) + ". Tu partida se guarda sola en el servidor y la recuperas en cualquier móvil (o en la web) entrando con tu nombre."));
            l.addView(button("☁ Guardar ahora", 0xFF2E5B8A, v -> { game.saveQuiet(this); Cloud.upload(this, (ok, err) -> { select(0); say(err == null ? "Partida guardada en la nube" : err, err == null); }); }));
            l.addView(button("Cerrar sesión", 0xFF8A2B2B, v -> new AlertDialog.Builder(this).setTitle("Cerrar sesión")
                    .setMessage("Tu partida queda guardada en tu cuenta y se borra de este móvil. Para volver a jugar tendrás que entrar otra vez.")
                    .setPositiveButton("Cerrar sesión", (dl, w) -> logout()).setNegativeButton("Cancelar", null).show()));
        }
        l = fold(root, "🔔 Avisos", "av", false);
        l.addView(note("Te avisa cuando empieza a llamarte (hambre, fuerza, sueño), otra vez a la hora si sigue esperando, si se lleva un error de cuidado, si enferma, si hay 3 cacas, si va a digievolucionar o si muere."));
        l.addView(button("🔔 Probar notificación", 0xFF2E5B8A, v -> {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1); return;
            }
            Notifier.notify(this, (game.hasPet() ? Data.name(game.id) : "Sky-Mon") + " te saluda", "Si ves esto, los avisos funcionan");
        }));
        android.app.AlarmManager am = getSystemService(android.app.AlarmManager.class);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms())
            l.addView(button("⏰ Permitir avisos a la hora exacta", 0xFFB5751B, v ->
                    startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + getPackageName())))));
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName()))
            l.addView(button("🔋 Quitar el ahorro de batería a Sky-Mon", 0xFFB5751B, v ->
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))));
        l.addView(button("Notificaciones de Sky-Mon", Theme.BTN, v ->
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))));
        l.addView(button("Empezar de nuevo con un huevo", 0xFF8A2B2B, v -> new AlertDialog.Builder(this)
                .setTitle("¿Seguro?").setMessage("Perderás a " + Data.name(game.id) + " (si no lo guardas en el Backup).")
                .setPositiveButton("Sí", (dl, w) -> { Social.retirePet(this, game); game.id = -1; game.save(this); select(0); })
                .setNegativeButton("No", null).show()));
    }

    static String digimentalName(int i) { return i == 2 ? "Digimental de los Milagros" : "Digimental " + (i + 1); }

    /** Que hace un Digimental: que Digimon lo usan, en que se convierten y como se usa. */
    private void showDigimental(int i) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (20 * d), (int) (8 * d), (int) (20 * d), 0);
        ImageView big = new ImageView(this);
        android.graphics.Bitmap b = Data.item(this, String.format("digimental_%02d", i));
        if (b != null) big.setImageDrawable(Data.crisp(this, b));
        boolean have = (game.digimentals & (1 << i)) != 0;
        if (!have) big.setAlpha(0.35f);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams((int) (72 * d), (int) (72 * d));
        bl.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(big, bl);
        StringBuilder t = new StringBuilder(have ? "✅ Lo tienes\n\n" : "🔒 Aún no lo tienes\n\n");
        int usableNow = -1;
        boolean any = false;
        for (int[] ar : Data.armor) {
            if (ar[1] != i) continue;
            any = true;
            t.append("✨ ").append(Data.name(ar[0])).append("  →  ").append(Data.name(ar[2]));
            Data.Digi to = Data.digi(ar[2]);
            if (to != null) t.append(" (").append(Data.STAGES[Math.min(to.stage, 6)]).append(")");
            if (game.id == ar[0]) { t.append("  ← ¡el tuyo!"); if (have) usableNow = ar[2]; }
            t.append("\n");
        }
        if (!any) t.append("Todavía ningún Digimon lo usa para la Armor Digievolución. Guárdalo: iremos añadiendo más.\n");
        t.append("\nCómo se usa:\n")
                .append("1. Consíguelo ganando combates: jefe de zona 40 %, online 10 %, zona 8 %, combate libre 5 %.\n")
                .append("2. Ten al Digimon que lo usa (el de la lista).\n")
                .append("3. En Más aparece el botón «✨ Armor Digievolución». Púlsalo y evoluciona al momento.\n")
                .append("El Digimental se gasta al usarlo.");
        TextView tv = new TextView(this);
        tv.setText(t.toString());
        tv.setTextSize(15);
        tv.setLineSpacing(3 * d, 1f);
        tv.setPadding(0, (int) (10 * d), 0, 0);
        box.addView(tv);
        AlertDialog.Builder db = new AlertDialog.Builder(this).setTitle(digimentalName(i)).setView(box).setNegativeButton("Cerrar", null);
        final int target = usableNow;
        if (target >= 0) db.setPositiveButton("✨ Usarlo ahora", (dl, w) -> { if (game.armorEvolve()) { select(0); showEvolution("¡Armor Digievolución!"); } });
        db.show();
    }

    private void backup(int slot, Game stored) {
        if (stored == null) {
            if (!game.hasPet() || game.dead != 0) { Sfx.error(this); return; }
            prefs.edit().putString("bk" + slot, game.toJson().toString()).apply();
            game.id = -1; game.save(this);
            Sfx.ok(this);
            select(0);
        } else {
            if (game.hasPet() && game.dead == 0) prefs.edit().putString("bk" + slot, game.toJson().toString()).apply();
            else prefs.edit().remove("bk" + slot).apply();
            stored.lastRealMs = System.currentTimeMillis();     // el tiempo guardado no corre
            game.fromJson(stored.toJson());
            game.save(this);
            Sfx.ok(this);
            select(0);
        }
        buildMoreList();
    }

    // ---- Library: vistos (rivales) y conseguidos (los tuyos)
    private Set<Integer> setFrom(String key) {
        Set<Integer> s = new HashSet<>();
        for (String x : prefs.getString(key, "").split(",")) if (!x.isEmpty()) try { s.add(Integer.parseInt(x)); } catch (Exception ignored) { }
        return s;
    }
    Set<Integer> gotSet() { return setFrom("got"); }
    Set<Integer> seenSet() { return setFrom("seen"); }
    private void addTo(String key, int id) {
        if (id < 0) return;
        Set<Integer> s = setFrom(key);
        if (s.add(id)) { StringBuilder b = new StringBuilder(); for (int x : s) b.append(x).append(','); prefs.edit().putString(key, b.toString()).apply(); }
    }
    private void markGot(int id) { addTo("got", id); }
    void markSeen(int id) { addTo("seen", id); }

    // ================================================================== NAVEGACION

    private View buildNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(CARD);
        String[] icons = {"home", "map", "book", "gear", "guild", "social", "shop", "play", "tales"};
        String[] names = {"Inicio", "Mapa", "Guía", "Más", "Guild", "Social", "Tienda", "Jugar", "Tales"};
        for (int i = 0; i < 9; i++) {
            final int idx = i;
            final String ic = icons[i];
            TextView tv = new TextView(this) {
                @Override protected void onDraw(Canvas c) {
                    float w = getWidth(), h = getHeight(), s = h * 0.42f;
                    Paint px = new Paint();                               // sin suavizar: pixel art nitido
                    if (navOf(currentTab) == idx) {                       // pestana elegida: caja pixel con el color del tema
                        Theme.Box sel = new Theme.Box(Theme.mix(CARD, ACCENT, 0.22f), d, false);
                        sel.setStroke(1, ACCENT);
                        sel.setBounds((int) (w * 0.08f), (int) (h * 0.05f), (int) (w * 0.92f), (int) (h * 0.95f));
                        sel.draw(c);
                    }
                    android.graphics.Bitmap ib = Data.item(getContext(), "nav_" + ic);
                    RectF ir = new RectF(w / 2 - s / 2, h * 0.1f, w / 2 + s / 2, h * 0.1f + s);
                    if (ib != null) {
                        float k = Math.min(s / ib.getWidth(), s / ib.getHeight()), iw = ib.getWidth() * k, ih = ib.getHeight() * k;
                        Data.draw(c, ib, new RectF(ir.centerX() - iw / 2, ir.bottom - ih, ir.centerX() + iw / 2, ir.bottom), px);
                    } else Icons.draw(c, ic, ir);
                    if ("social".equals(ic) && Icons.socialCount > 0) {   // +N: avisos de Social (guild, amigos, retos)
                        String t = Icons.socialCount > 9 ? "+9" : "+" + Icons.socialCount;
                        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
                        tp.setTypeface(Theme.font()); tp.setTextSize(11 * d); tp.setColor(Color.WHITE);
                        float bw = tp.measureText(t) + 8 * d, bh = 15 * d, bx = w / 2 + s * 0.18f, by = h * 0.04f;
                        float u = Math.max(1, Math.round(1.5f * d));
                        Paint bp = new Paint();
                        bp.setColor(0xFF14182B);                          // borde en escalon
                        c.drawRect(bx + u, by, bx + bw - u, by + bh, bp); c.drawRect(bx, by + u, bx + bw, by + bh - u, bp);
                        bp.setColor(0xFFE2483F);
                        c.drawRect(bx + u, by + u, bx + bw - u, by + bh - u, bp);
                        bp.setColor(0xFFFF7A6E);
                        c.drawRect(bx + 2 * u, by + u, bx + bw - 2 * u, by + 2 * u, bp);
                        c.drawText(t, bx + 4 * d, by + bh - 4 * d, tp);
                    }
                    super.onDraw(c);
                }
            };
            tv.setText(names[i]);
            tv.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            tv.setPadding(0, 0, 0, (int) (8 * d));
            tv.setTextSize(10);
            tv.setTypeface(Theme.font());
            if (idx == 8) {                       // Tales: a la derecha de Jugar, abre la lista de capitulos
                tv.setTextColor(TEXT2);
                tv.setOnClickListener(v -> {
                    Sfx.tab(this);
                    v.setScaleX(0.85f); v.setScaleY(0.85f);
                    v.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new OvershootInterpolator(3f)).start();
                    if (currentTab != 8) select(8);
                });
                tabs[i] = tv;
                if (talesOn()) nav.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
                continue;
            }
            tv.setOnClickListener(v -> {
                // Inicio cierra todo lo que haya abierto (estado, perfil, tienda, esperas online...) y vuelve a la pantalla principal
                if (idx == 0 && Cloud.on(this)) {
                    onlineWaiting = false;
                    roomCodeListener = null;
                    if (overlayBusy) closeOverlay();
                    guideFocus = -1;
                }
                if (currentTab != idx) Sfx.tab(this);
                v.setScaleX(0.85f); v.setScaleY(0.85f);
                v.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new OvershootInterpolator(3f)).start();
                select(idx);
            });
            tabs[i] = tv;
            if (i == 6 || i == 4) continue;      // la Tienda va dentro de "Más" y el Guild dentro de "Social"
            nav.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        return nav;
    }

    /** Tales solo lo ve la cuenta de Aitor ("Sky"), y solo si lo activa en Ajustes. */
    private boolean isOwner() { String n = Cloud.name(this); return n != null && n.trim().equalsIgnoreCase("Sky"); }
    private boolean talesOn() { return isOwner() && prefs.getBoolean("tales", false); }

    /** Vuelve a montar la barra de abajo (al activar o quitar Tales). */
    private void rebuildNav() {
        if (navBar == null || !(navBar.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) navBar.getParent();
        int i = parent.indexOfChild(navBar);
        ViewGroup.LayoutParams lp = navBar.getLayoutParams();
        int vis = navBar.getVisibility();
        parent.removeView(navBar);
        navBar = buildNav();
        navBar.setVisibility(vis);
        parent.addView(navBar, i, lp);
        parent.requestApplyInsets();
    }

    // ---- Tales: su propio apartado con la lista de capitulos
    private View pageTales;
    private LinearLayout talesList;

    private View buildTalesPage() {
        ScrollView sv = new ScrollView(this);
        talesList = column();
        sv.addView(talesList);
        sv.setVisibility(View.GONE);
        return sv;
    }

    /** Capitulos de orden.txt, cada uno con su nombre (@capitulo) y una frase de su principio. */
    private java.util.List<String[]> talesChapters() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        java.util.List<String> ids = new java.util.ArrayList<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("tales/historia/orden.txt"), "UTF-8"))) {
            String l;
            while ((l = r.readLine()) != null) if (!l.trim().isEmpty() && !l.trim().startsWith("#")) ids.add(l.trim());
        } catch (Exception e) { /* sin orden */ }
        if (ids.isEmpty()) ids.add("prologo");
        for (String id : ids) {
            String tt = id.substring(0, 1).toUpperCase() + id.substring(1), first = "";
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("tales/historia/" + id + ".txt"), "UTF-8"))) {
                String l;
                while ((l = r.readLine()) != null) {
                    l = l.trim();
                    if (l.startsWith("@capitulo ")) tt = l.substring(10).trim();
                    else if (first.isEmpty() && l.startsWith("Narrador:")) first = l.substring(9).trim();
                    if (!first.isEmpty() && !tt.isEmpty()) break;
                }
            } catch (Exception e) { /* nombre por defecto */ }
            if (first.length() > 110) first = first.substring(0, 107) + "…";
            out.add(new String[]{id, tt, first});
        }
        return out;
    }

    private void buildTalesList() {
        LinearLayout l = talesList;
        l.removeAllViews();
        l.addView(title("⚔ Tales"));
        l.addView(note("El modo historia. Elige un capítulo: siempre empieza desde el principio."));
        int n = 0;
        for (String[] ch : talesChapters()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF3A1430, 0xFF141D33});
            bg.setCornerRadius(20 * d);
            bg.setStroke((int) (2 * d), 0xFF8A2E3A);
            card.setBackground(bg);
            TextView num = new TextView(this);
            num.setText("CAPÍTULO " + n); num.setTextColor(0xFFFF8FA8); num.setTextSize(12); num.setTypeface(Theme.font());
            num.setLetterSpacing(0.15f);
            card.addView(num);
            TextView t = new TextView(this);
            t.setText(ch[1]); t.setTextColor(Color.WHITE); t.setTextSize(21); t.setTypeface(Theme.font());
            t.setShadowLayer(0.01f, 2 * d, 2 * d, 0xFF000000);
            card.addView(t);
            if (!ch[2].isEmpty()) card.addView(note(ch[2]));
            final String id = ch[0];
            card.addView(button("▶ Empezar", 0xFF8A2E3A, v -> openTales(id)));
            LinearLayout.LayoutParams lp = wrap();
            card.setLayoutParams(lp);
            l.addView(card);
            n++;
        }
    }

    /** Boton de abajo que se ilumina: la Tienda cuelga de "Más". */
    static int navOf(int page) { return page == 6 ? 3 : page == 4 ? 5 : page; }

    /** Social y Guild comparten boton abajo: arriba se elige con dos pestanas. */
    private View buildSocialHost() {
        LinearLayout host = new LinearLayout(this);
        host.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), 0);
        segSocial = segment("👤 Social", v -> { if (currentTab != 5) { Sfx.tab(this); select(5); } });
        segGuild = segment("🛡 Guild", v -> { if (currentTab != 4) { Sfx.tab(this); select(4); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (42 * d), 1);
        lp.setMargins((int) (4 * d), 0, (int) (4 * d), 0);
        bar.addView(segSocial, lp);
        bar.addView(segGuild, new LinearLayout.LayoutParams(lp));
        host.addView(bar);
        FrameLayout sub = new FrameLayout(this);
        sub.addView(pageSocial); sub.addView(pageGuild);
        host.addView(sub, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return host;
    }

    private TextView segment(String text, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(14);
        tv.setTypeface(Theme.font());
        tv.setOnClickListener(l);
        return tv;
    }

    void select(int i) {
        boolean changed = i != currentTab;
        currentTab = i;
        if (i == 1) buildMapList();
        if (i == 2) buildGuideList();
        if (i == 3) buildMoreList();
        if (i == 4 && changed) Social.refreshGuild(this);
        if (i == 5 && changed) Social.refreshPage(this);
        if (i == 6) Shop.refreshPage(this);
        if (i == 7) Games.refreshPage(this);
        if (i == 8) buildTalesList();
        // Social (5) y Guild (4) viven juntos dentro de socialHost
        View[] top = {pageHome, pageMap, pageGuide, pageMore, socialHost, socialHost, pageShop, pageGames, pageTales};
        View target = top[i];
        for (View v : new View[]{pageHome, pageMap, pageGuide, pageMore, socialHost, pageShop, pageGames, pageTales}) {
            if (v == target) {
                v.setVisibility(View.VISIBLE);
                if (changed) { v.setAlpha(0f); v.setTranslationY(24 * d); v.animate().alpha(1f).translationY(0).setDuration(240).start(); }
            } else v.setVisibility(View.GONE);
        }
        if (i == 4 || i == 5) {
            pageSocial.setVisibility(i == 5 ? View.VISIBLE : View.GONE);
            pageGuild.setVisibility(i == 4 ? View.VISIBLE : View.GONE);
            segSocial.setBackground(round(i == 5 ? 0xFF2E5B8A : CARD, 14));
            segGuild.setBackground(round(i == 4 ? 0xFF2E5B8A : CARD, 14));
            segSocial.setTextColor(i == 5 ? Color.WHITE : TEXT2);
            segGuild.setTextColor(i == 4 ? Color.WHITE : TEXT2);
            segGuild.setText(Icons.guildAlert && i != 4 ? "🛡 Guild  ●" : "🛡 Guild");
        }
        for (int k = 0; k < 9; k++) {
            tabs[k].setTextColor(k == navOf(i) ? ACCENT : TEXT2);
            tabs[k].invalidate();
        }
    }

    // ================================================================== piezas de interfaz

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding((int) (16 * d), (int) (16 * d), (int) (16 * d), (int) (16 * d));
        return l;
    }

    TextView title(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(Theme.TEXT);
        tv.setTextSize(24);
        tv.setTypeface(Theme.font());
        tv.setPadding((int) (4 * d), (int) (6 * d), 0, (int) (12 * d));
        return tv;
    }

    TextView section(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(ACCENT);
        tv.setTextSize(15);
        tv.setTypeface(Theme.font());
        tv.setPadding((int) (4 * d), (int) (14 * d), 0, (int) (6 * d));
        return tv;
    }

    TextView note(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(TEXT2);
        tv.setTextSize(13);
        tv.setPadding((int) (4 * d), (int) (4 * d), 0, (int) (8 * d));
        return tv;
    }

    /** Fondo de cualquier caja: pixel art del tema (los paneles del color de tarjeta llevan el marco elegido). */
    GradientDrawable round(int color, float r) {
        GradientDrawable g = Theme.box(color, d);
        g.setCornerRadius(r * d);
        return g;
    }

    LinearLayout.LayoutParams wrap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, (int) (5 * d), 0, (int) (5 * d));
        return lp;
    }

    TextView button(String s, int color, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(Theme.TEXT);
        tv.setTextSize(15);
        tv.setTypeface(Theme.font());
        tv.setLetterSpacing(0.03f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding((int) (10 * d), (int) (14 * d), (int) (10 * d), (int) (14 * d));
        tv.setBackground(Theme.button(color, d));
        tv.setShadowLayer(0.01f, 0, 1.5f * d, 0x66000000);
        tv.setOnClickListener(v -> {
            v.setScaleX(0.94f); v.setScaleY(0.94f);
            v.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(new OvershootInterpolator(3f)).start();
            Sfx.tap(this);
            l.onClick(v);
        });
        tv.setLayoutParams(wrap());
        return tv;
    }
}
