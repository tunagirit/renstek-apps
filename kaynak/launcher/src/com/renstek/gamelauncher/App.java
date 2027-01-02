package com.renstek.gamelauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import renstek.core.Feel;
import renstek.core.Text;
import renstek.core.Ui;

/** Bütün ekranlar. Görünüm renstek-sudoku App.java ile aynıdır; birinde değişen ötekinde de değişir. */
final class App extends Ui implements Installs.Listener {
    static final String VERSION = "0.1.7";
    private static final String SELF = "com.renstek.gamelauncher", SELF_REPO = "tunagirit/renstek-apps";
    /** Bu süreden eski sürüm bilgisi ekrana dönünce yenilenir; izin ekranından dönüş de bu süre beklenir (ms). */
    private static final long FRESH = 10 * 60 * 1000;

    // Ekranlar
    private static final int HOME = 0, DETAIL = 1, SETTINGS = 2, LANGUAGES = 3, SHOT = 4, CHANGES = 5;
    // Alttan açılan paneller
    private static final int NONE = 0, PICK = 1, ASK = 2, FOREIGN = 3, ERROR = 4;
    // Dokunma kimlikleri
    private static final int GO = 1, CLOSE = 2, BACK = 3, SWALLOW = 4, OPEN = 5, ACT = 6, CANCEL = 7, ALL = 8, REFRESH = 9, SHOW = 10,
            REMOVE = 11, ROW = 12, CHOOSE = 13, TONGUE = 14, ALLOW = 15, RETRY = 16, TAB = 17, NEWS = 18;
    private static final int MODE = 0, DARK = 1, LANG = 2, SOUND = 3, HAPTIC = 4;
    private static final String[] SETTING = {"mode", "dark", "language", "sound", "haptic"};
    private static final int[] SETTING_DEFAULT = {0, 0, 0, 1, 1}, GROUP = {3, 2};
    /** Listeden seçilen ayarların seçenek sayısı; 0 açma/kapama. */
    private static final int[] OPTIONS = {3, 2, -1, 0, 0};

    private final MainActivity home;
    private final Installs installs;
    private final SharedPreferences store;
    private final Feel feel;
    private boolean ticked;
    private Text text;
    private boolean auto;
    private String locale;
    private final Path back = path("M 15 5 L 8 12 L 15 19"), gear = path("M 4 7 L 13 7 M 19 7 L 20 7 M 4 17 L 5 17 M 11 17 L 20 17 O 16 7 3 O 8 17 3"),
            check = path("M 5 13 L 10 18 L 19 6"), again = path("M 19 3.500 L 19 8 L 14.500 8");

    /** Ana ekranda görünen: 0 oyunlar, 1 uygulamalar. */
    private int tab;
    private int screen = HOME, sheet = NONE, pick;
    private float enter = 1, slide = 1, spin;
    private boolean deeper;
    /** Dönünce liste ve ayrıntı bırakıldığı yerde kalsın. */
    private float homeScroll, detailScroll;

    // Ayarlar
    private final int[] set = new int[SETTING.length];
    private final int accent = ORANGE, onAccent = ON_ORANGE;
    private int mine;
    private boolean light, wasNight;
    /** Alt çubuk: yatık telefonda sağda durur. */
    private boolean side;
    private int strip;

    // Oyunlar
    private Game[] games;
    private final HashMap<String, Installs.Installed> have = new HashMap<String, Installs.Installed>();
    private final HashMap<String, Long> latest = new HashMap<String, Long>();
    private final HashMap<String, Bitmap> icons = new HashMap<String, Bitmap>();
    private String selfIcon;
    private Game game;
    private final HashMap<String, Bitmap> shots = new HashMap<String, Bitmap>();
    private final HashSet<String> asked = new HashSet<String>();

    /** Değişiklik günlükleri: repo + dil → sürümler; boş dizi ulaşılamadı demek. */
    private final HashMap<String, String[][]> news = new HashMap<String, String[][]>();
    private String newsRepo;

    // Denetim
    private final HashSet<String> waiting = new HashSet<String>();
    private boolean checking, byHand;
    private int reached;
    private long checked;

    // Kurulum
    private String busy, permit, foreign, failed, failure;
    private int percent, total;
    private final ArrayList<String> queue = new ArrayList<String>();
    /** Kısa bilgi; altta birkaç saniye durur. */
    private String note;
    private final Runnable hush = new Runnable() {
        public void run() {
            note = null;
            invalidate();
        }
    };

    // Tam ekran görüntü
    private float shotAt, shotDown, shotFrom;
    private int shotTo;
    private boolean shotDrag;

    App(MainActivity a, Installs installs) {
        super(a);
        home = a;
        this.installs = installs;
        store = a.getSharedPreferences("launcher", Context.MODE_PRIVATE);
        speak();
        feel = new Feel(a, new int[] {R.raw.dugme, R.raw.dugme, R.raw.dugme, R.raw.hata, R.raw.tamam, R.raw.tamam});
        for (int i = 0; i < set.length; i++) set[i] = store.getInt(SETTING[i], SETTING_DEFAULT[i]);
        style();
        mute = SWALLOW;
        again.addArc(new RectF(4, 4, 20, 20), 0, 328);
        selfIcon = asset("simge.svg");
        games = Game.list(store.getString("list", null));
        if (games == null) games = Game.list(asset("oyunlar.json"));
        // Son bilinen sürümler: düğmeler açılışta hemen doğru görünsün
        for (int i = -1; i < games.length; i++) {
            String r = i < 0 ? SELF_REPO : games[i].repo;
            if (store.contains("v:" + r)) latest.put(r, store.getLong("v:" + r, 0));
        }
    }

    void start() {
        look();
        resume();
        refresh(false);
    }

    private String asset(String name) {
        try {
            InputStream in = getContext().getAssets().open(name);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            in.close();
            return o.toString("UTF-8");
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private String t(String k) {
        return text.get(k);
    }

    /** Seçilen dili, seçilmemişse telefonunkini yükler. */
    private void speak() {
        locale = Locale.getDefault().toString();
        int i = Text.find(store.getString("lang", ""));
        auto = i < 0;
        if (auto) i = Text.system();
        if (!readable(i)) i = Text.find("en");
        if (text == null || text.lang != i) text = new Text(activity, i);
        language(i);
    }

    private boolean turkish() {
        return Text.LANGS[text.lang][0].equals("tr");
    }

    private void style() {
        wasNight = night();
        light = set[MODE] == 1 || set[MODE] == 0 && !wasNight;
        int th = light ? 0 : 1 + set[DARK];
        strip = th == 0 ? 0xFFDFE0E5 : th == 1 ? 0xFF26272D : 0xFF131316;
        mine = light ? mix(accent, 0xFF000000, .32f) : mix(accent, 0xFFFFFFFF, .3f);
        feel.sound = set[SOUND] == 1;
        feel.haptic = set[HAPTIC] == 1;
        colors(th == 0 ? 0xFFECECEF : th == 1 ? 0xFF1B1C20 : 0xFF000000, th == 0 ? 0xFFFFFFFF : th == 1 ? 0xFF2B2C33 : 0xFF17171A,
                light ? 0xFF1B1B1D : 0xFFF1F1F3, light ? 0xFF66666D : 0xFFA3A3AD, light ? 0xFFD3D3D9 : 0xFF3B3C44, light);
    }

    void configured() {
        if (!locale.equals(Locale.getDefault().toString())) speak();
        if (night() != wasNight) style();
        invalidate();
    }

    void close() {
        feel.close();
    }

    void pause() {
        feel.rest();
    }

    // --- oyun durumu ---

    /** Kurulu sürümleri yeniden okur. */
    private void look() {
        have.clear();
        for (Game g : games) {
            Installs.Installed i = installs.installed(g.id);
            if (i != null) have.put(g.id, i);
        }
        invalidate();
    }

    private long latest(String repo) {
        Long v = latest.get(repo);
        return v == null ? Rules.ASKING : v;
    }

    private int state(Game g) {
        Installs.Installed i = have.get(g.id);
        return i == null ? Rules.state(null, 0, false, 0, latest(g.repo)) : Rules.state(i.version, i.code, i.ours, g.floor, latest(g.repo));
    }

    private boolean selfOld() {
        return latest(SELF_REPO) > Rules.version(VERSION);
    }

    /** Launcher en sonda: kendini güncelleyince kapanır. */
    private ArrayList<String> old() {
        ArrayList<String> l = new ArrayList<String>();
        for (Game g : games) if (state(g) == Rules.UPDATE) l.add(g.id);
        if (selfOld()) l.add(SELF);
        return l;
    }

    private Game find(String id) {
        for (Game g : games) if (g.id.equals(id)) return g;
        return null;
    }

    private String name(String id) {
        Game g = find(id);
        return g == null ? "Renstek Apps" : g.name(turkish());
    }

    private void refresh(boolean hand) {
        if (checking || busy != null) return;
        checking = true;
        byHand = hand;
        reached = 0;
        installs.catalog();
        invalidate();
    }

    public void catalog(String json) {
        Game[] l = Game.list(json);
        if (l != null) {
            Modern.save(store.edit().putString("list", json));
            games = l;
            icons.clear();
            if (game != null) {
                game = find(game.id);
                if (game == null && (screen == DETAIL || screen == SHOT || screen == CHANGES && !SELF_REPO.equals(newsRepo))) show(HOME, false);
            }
            look();
        }
        // Açılamayan görüntüler yeniden istenir
        if (screen == DETAIL) load();
        waiting.clear();
        waiting.add(SELF_REPO);
        for (Game g : games) waiting.add(g.repo);
        for (String r : waiting) installs.latest(r);
    }

    public void latest(String repo, String tag) {
        if (!waiting.remove(repo)) return;
        if (tag != null) {
            reached++;
            long v = Rules.version(tag);
            latest.put(repo, v);
            Modern.save(store.edit().putLong("v:" + repo, v));
        } else if (latest(repo) == Rules.ASKING) latest.put(repo, Rules.FAILED);
        invalidate();
        if (!waiting.isEmpty()) return;
        checking = false;
        if (reached > 0) checked = SystemClock.elapsedRealtime();
        look();
        if (!byHand || busy != null) return;
        if (reached < games.length + 1) say(t("e_net"));
        else if (old().isEmpty()) say(t("current"));
    }

    private void say(String s) {
        note = s;
        removeCallbacks(hush);
        postDelayed(hush, 3500);
        invalidate();
    }

    public void back() {
        look();
        resume();
        if (checked == 0 || SystemClock.elapsedRealtime() - checked > FRESH) refresh(false);
    }

    // --- kurulum ---

    private void install(String id) {
        if (busy != null) return;
        Game g = find(id);
        if (g == null && !id.equals(SELF)) return;
        String repo = g == null ? SELF_REPO : g.repo;
        long v = latest(repo);
        if (v < 0) return;
        if (!installs.canInstall()) {
            // İzin ekranındayken Android launcher'ı kapatabilir; bekleyenler bu yüzden saklanır
            permit = id;
            StringBuilder b = new StringBuilder(id);
            for (String q : queue) b.append(' ').append(q);
            Modern.save(store.edit().putString("wait", b.toString()).putLong("waitAt", System.currentTimeMillis()));
            open(ASK);
            return;
        }
        busy = id;
        percent = 0;
        installs.install(id, Rules.apk(repo, v));
        invalidate();
    }

    /** İzin verildiyse bekleyen kurulum kendiliğinden başlar. */
    private void resume() {
        String s = store.getString("wait", null);
        if (s == null || busy != null) return;
        if (Math.abs(System.currentTimeMillis() - store.getLong("waitAt", 0)) > FRESH) {
            forget();
            return;
        }
        if (!installs.canInstall()) {
            permit = s.split(" ")[0];
            if (sheet != ASK) open(ASK);
            return;
        }
        ArrayList<String> l = new ArrayList<String>(Arrays.asList(s.split(" ")));
        forget();
        String first = l.remove(0);
        queue.clear();
        queue.addAll(l);
        if (!l.isEmpty()) total = Math.max(total, l.size() + 1);
        install(first);
    }

    private void forget() {
        permit = null;
        Modern.save(store.edit().remove("wait").remove("waitAt"));
        if (sheet == ASK) sheet = NONE;
    }

    private void all() {
        ArrayList<String> l = old();
        if (busy != null || l.isEmpty()) return;
        queue.clear();
        queue.addAll(l);
        total = l.size();
        failed = failure = null;
        next();
    }

    private void next() {
        while (busy == null && permit == null && !queue.isEmpty()) install(queue.remove(0));
        if (busy == null && permit == null) total = 0;
    }

    private void stop() {
        queue.clear();
        total = 0;
        installs.cancel();
        busy = null;
        forget();
        look();
    }

    public void progress(String id, int pct) {
        if (!id.equals(busy)) return;
        percent = pct;
        invalidate();
    }

    public void finished(String id, String error) {
        if (!id.equals(busy)) return;
        busy = null;
        look();
        boolean bulk = total > 0, bad = error != null && !error.equals("cancel");
        if (bad && (!bulk || failed == null)) {
            failed = id;
            failure = t("e_" + error);
        }
        if (bulk) {
            // Bir oyunun hatası ötekileri durdurmaz; bağlantı ya da yer yoksa sürdürmenin anlamı yok
            if (bad && (error.equals("net") || error.equals("space"))) queue.clear();
            next();
            if (total > 0) return;
            if (failed == null && old().isEmpty()) say(t("current"));
        }
        if (failed != null && busy == null) {
            feel.play(Feel.ERROR);
            open(ERROR);
        }
        else if (error == null) feel.play(Feel.DONE);
    }

    // --- görüntüler ---

    private void load() {
        if (game == null) return;
        for (String u : game.shots) if (shots.get(u) == null && asked.add(u)) installs.image(u);
    }

    public void image(String url, Bitmap b) {
        // Önce saklanan, ardından yenisi gelebilir; açılamayan sonra yeniden istenir
        if (!asked.contains(url)) return;
        if (b == null) asked.remove(url);
        else shots.put(url, b);
        invalidate();
    }

    // --- değişiklikler ---

    private String newsKey(String repo) {
        return repo + (turkish() ? ".tr" : ".en");
    }

    private void openNews(boolean self) {
        newsRepo = self ? SELF_REPO : game.repo;
        String k = newsKey(newsRepo);
        // Launcher'ın kendi günlüğü pakettedir, internetsiz de açılır
        if (self && news.get(k) == null) news.put(k, Rules.changes(asset(turkish() ? "CHANGELOG.md" : "CHANGELOG.en.md")));
        if (news.get(k) != null && news.get(k).length == 0) news.remove(k);
        show(CHANGES, true);
        installs.changes(newsRepo, turkish());
    }

    public void changes(String repo, boolean tr, String md) {
        String k = repo + (tr ? ".tr" : ".en");
        String[][] c = md == null ? new String[0][] : Rules.changes(md);
        String[][] was = news.get(k);
        // Yeni yayının hemen ardından eski kopya gelebilir; bilinen daha yeniyse kalır
        if (was != null && was.length > 0 && (c.length == 0 || Rules.version(c[0][0]) < Rules.version(was[0][0]))) return;
        news.put(k, c);
        invalidate();
    }

    private String date(String iso) {
        try {
            int y = Integer.parseInt(iso.substring(0, 4)), m = Integer.parseInt(iso.substring(5, 7)), d = Integer.parseInt(iso.substring(8));
            return DateFormat.getDateInstance(DateFormat.LONG, Modern.locale(Text.LANGS[text.lang][0])).format(new GregorianCalendar(y, m - 1, d).getTime());
        } catch (RuntimeException e) {
            return iso;
        }
    }

    private void changesPage() {
        float l = column(520), rr = x0 + x1 - l, y = page(), w = rr - l - 32 * dp, gap = 10 * dp;
        String[][] all = news.get(newsKey(newsRepo));
        if (all == null || all.length == 0) {
            text(all == null ? "…" : t("e_net"), (l + rr) / 2, y + 70 * dp, 17 * dp, muted, CENTER, normal, rr - l);
            y += 140 * dp;
        } else for (String[] v : all) {
            float h = 50 * dp;
            for (int i = 2; i < v.length; i++) h += line(v[i], 0, 0, w, false) + 8 * dp;
            h += 8 * dp;
            if (y < getHeight() && y + h > 0) {
                box(l, y, rr, y + h, 16 * dp, tile);
                float dw = text(date(v[1]), rr - 16 * dp, y + 27 * dp, 14 * dp, muted, RIGHT, normal, w * .6f);
                text(v[0], l + 16 * dp, y + 26 * dp, 19 * dp, ink, LEFT, bold, w - dw - 12 * dp);
                float yy = y + 50 * dp;
                for (int i = 2; i < v.length; i++) yy += line(v[i], l + 16 * dp, yy, w, true) + 8 * dp;
            }
            y += h + gap;
        }
        endPage(y - gap, t("changes"));
    }

    /** Günlükteki tek satır; maddelerin noktası solda asılı durur. Yüksekliğini döndürür. */
    private float line(String s, float x, float y, float w, boolean draw) {
        boolean dot = s.startsWith("• ");
        float in = dot ? 16 * dp : 0;
        if (dot && draw) {
            paint.setColor(accent);
            canvas.drawCircle(x + 4 * dp, y + 11 * dp, 2.5f * dp, paint);
        }
        return paragraph(dot ? s.substring(2) : s, x + in, y, w - in, 16 * dp, dot ? ink : muted, draw);
    }

    // --- akış ---

    private void show(int s, boolean in) {
        if (screen == HOME) homeScroll = scroll;
        if (screen == DETAIL) detailScroll = scroll;
        screen = s;
        deeper = in;
        sheet = NONE;
        enter = 0;
        focusId = -1;
        resetScroll();
        // Sınır ilk çizimde yeniden hesaplanır
        if (!in && s == HOME) scroll = scrollMax = homeScroll;
        if (!in && s == DETAIL) scroll = scrollMax = detailScroll;
        if (s == HOME) {
            shots.clear();
            asked.clear();
        }
        invalidate();
    }

    private void open(int s) {
        sheet = s;
        slide = 0;
        focusId = -1;
        invalidate();
    }

    private void closeSheet() {
        if (sheet == ASK) stop();
        if (sheet == ERROR) failed = failure = null;
        sheet = NONE;
        focusId = -1;
    }

    private boolean goBack() {
        if (sheet != NONE) closeSheet();
        else if (screen == HOME) return false;
        else show(screen == LANGUAGES ? SETTINGS : screen == SHOT || screen == CHANGES && !SELF_REPO.equals(newsRepo) ? DETAIL : screen == CHANGES ? SETTINGS : HOME, false);
        return true;
    }

    protected void touched(int id, boolean release) {
        feel.wake();
        ticked = release && id != SWALLOW;
        if (ticked) feel.play(Feel.TICK);
    }

    protected void click(int id, int a) {
        if (id == SWALLOW) return;
        boolean heard = ticked;
        ticked = false;
        if (!heard) feel.play(Feel.TICK);
        switch (id) {
            case GO: show(a, true); break;
            case NEWS: openNews(a == 1); break;
            case CLOSE: closeSheet(); break;
            case BACK: goBack(); break;
            case OPEN:
                game = games[a];
                show(DETAIL, true);
                load();
                break;
            case ACT: act(a); break;
            case CANCEL: stop(); break;
            case ALL: all(); break;
            case TAB:
                tab = a;
                scroll = 0;
                break;
            case REFRESH: refresh(true); break;
            case SHOW:
                show(SHOT, true);
                shotAt = shotTo = a;
                shotDrag = false;
                break;
            case REMOVE:
                sheet = NONE;
                installs.uninstall(a < 0 ? foreign : games[a].id);
                break;
            case ALLOW: installs.allowInstalls(); break;
            case RETRY: {
                String f = failed;
                closeSheet();
                install(f);
                break;
            }
            case ROW:
                if (a == LANG) languages();
                else if (OPTIONS[a] != 0) {
                    pick = a;
                    open(PICK);
                } else if (a != HAPTIC || feel.canVibrate) {
                    set[a] ^= 1;
                    Modern.save(store.edit().putInt(SETTING[a], set[a]));
                    style();
                }
                break;
            case CHOOSE:
                set[pick] = a;
                Modern.save(store.edit().putInt(SETTING[pick], a));
                closeSheet();
                style();
                break;
            case TONGUE:
                Modern.save(store.edit().putString("lang", a < 0 ? "" : Text.LANGS[a][0]));
                speak();
                show(SETTINGS, false);
                break;
        }
        invalidate();
    }

    /** Oyunun ana düğmesi; -1 launcher'ın kendisi. */
    private void act(int i) {
        if (i < 0) {
            failed = null;
            install(SELF);
            return;
        }
        Game g = games[i];
        switch (state(g)) {
            case Rules.PLAY: installs.open(g.id); break;
            case Rules.INSTALL: case Rules.UPDATE:
                failed = null;
                install(g.id);
                break;
            case Rules.OFFLINE: refresh(true); break;
            case Rules.FOREIGN:
                foreign = g.id;
                open(FOREIGN);
                break;
        }
    }

    protected boolean key(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) return goBack();
        if (screen == SHOT) {
            int d = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (d == 0) return false;
            shotTo = Math.max(0, Math.min(game.shots.length - 1, shotTo + (rtl ? -d : d)));
            return true;
        }
        return false;
    }

    /** Tam ekran görüntüde parmak yana kaydırır, dokunuş kapatır. */
    public boolean onTouchEvent(MotionEvent e) {
        if (screen != SHOT) return super.onTouchEvent(e);
        float d = (e.getX() - shotDown) / Math.max(1, getWidth()) * (rtl ? 1 : -1);
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                shotDown = e.getX();
                shotFrom = shotAt;
                shotDrag = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - shotDown) > 8 * dp) shotDrag = true;
                if (shotDrag) shotAt = Math.max(-.25f, Math.min(game.shots.length - .75f, shotFrom + d));
                break;
            case MotionEvent.ACTION_UP: {
                if (!shotDrag) {
                    feel.play(Feel.TICK);
                    goBack();
                    break;
                }
                // Hızlı çekişte kısa mesafe de yeter
                float need = e.getEventTime() - e.getDownTime() < 300 ? .06f : .3f;
                int to = Math.round(shotFrom) + (d > need ? 1 : d < -need ? -1 : 0);
                shotTo = Math.max(0, Math.min(game.shots.length - 1, to));
                shotDrag = false;
                break;
            }
            case MotionEvent.ACTION_CANCEL: shotDrag = false;
        }
        invalidate();
        return true;
    }

    // --- çizim: ortak parçalar (Sudoku ile aynı) ---

    protected void draw() {
        enter = run(enter, .2f);
        if (sheet != NONE) slide = run(slide, .22f);
        // Tam ekran görüntüde çubuk yok
        float right = x1, low = y1;
        side = x1 - x0 > (y1 - y0) * 1.05f && y1 - y0 < 480 * dp;
        if (screen != SHOT) {
            if (side) x1 -= 58 * dp;
            else y1 -= 54 * dp;
        }
        canvas.save();
        if (enter < 1) canvas.translate((1 - ease(enter)) * 28 * dp * (deeper == rtl ? -1 : 1), 0);
        if (screen != SHOT) mirror((x0 + x1) / 2);
        switch (screen) {
            case HOME: home(); break;
            case DETAIL: detail(); break;
            case SETTINGS: settings(); break;
            case LANGUAGES: tongues(); break;
            case CHANGES: changesPage(); break;
            default: shot();
        }
        unmirror();
        canvas.restore();
        if (screen != SHOT) toolbar(right, low);
        if (note != null && sheet == NONE) note();
        x1 = right;
        y1 = low;
        if (sheet != NONE) sheet();
        unmirror();
    }

    private void toolbar(float right, float low) {
        float w = getWidth(), h = getHeight();
        paint.setColor(strip);
        if (side) {
            canvas.drawRect(x1, 0, w, h, paint);
            hit(x1, 0, w, h, SWALLOW, 0, true);
        } else {
            canvas.drawRect(0, y1, w, h, paint);
            hit(0, y1, w, h, SWALLOW, 0, true);
        }
        float cx = (x1 + right) / 2, cy = (y1 + low) / 2, step = 60 * dp;
        if (screen != HOME) {
            // Geri düğmesi sayfanın sütunuyla hizalı; sağdan sola dillerde sağda durur
            float x = side ? cx : Math.max(x0, (x0 + right - 544 * dp) / 2) + 32 * dp, y = side ? low - step / 2 : cy;
            if (!side && rtl) x = x0 + right - x;
            mirror(x);
            item(back, x, y, BACK, 0);
            unmirror();
            return;
        }
        float l = column(x1 - x0 > 700 * dp ? 1000 : 520), gx = side ? cx : x0 + right - l - 12 * dp, gy = side ? y0 + step / 2 : cy, ax = side ? cx : gx - step, ay = side ? gy + step : cy;
        if (!side && rtl) {
            gx = x0 + right - gx;
            ax = x0 + right - ax;
        }
        item(gear, gx, gy, GO, SETTINGS);
        canvas.save();
        // Denetim sürerken döner; bitince turunu tamamlar
        if (checking || spin > 0) {
            spin += dt * 1.1f;
            if (spin >= 1) spin = checking ? spin - 1 : 0;
            canvas.rotate(360 * spin, ax, ay);
            more();
        }
        icon(again, ax, ay, 26 * dp, pressed(REFRESH, 0) ? mine : ink);
        canvas.restore();
        reach(ax, ay, REFRESH, 0);
        if (side) text("v" + VERSION, cx, low - 16 * dp, 13 * dp, muted, CENTER, normal, 52 * dp);
        else text("v" + VERSION, rtl ? x0 + right - l : l, cy, 13 * dp, muted, rtl ? RIGHT : LEFT, normal, 0);
    }

    private void item(Path p, float x, float y, int id, int arg) {
        arrow(p, x, y, 26 * dp, pressed(id, arg) ? mine : ink);
        reach(x, y, id, arg);
    }

    private void reach(float x, float y, int id, int arg) {
        hit(x - 29 * dp, y - 27 * dp, x + 29 * dp, y + 27 * dp, id, arg, false);
    }

    protected boolean fixed(int id) {
        return id == BACK || id == GO || id == REFRESH;
    }

    private void button(float l, float t, float rr, float b, String s, String side, int id, int arg, boolean main) {
        int c = main ? accent : tile;
        if (pressed(id, arg)) c = mix(c, ink, .12f);
        box(l, t, rr, b, 16 * dp, c);
        int fg = main ? onAccent : id == REMOVE ? light ? 0xFFC62828 : 0xFFFF8A80 : ink;
        float y = (t + b) / 2;
        if (side == null) text(s, (l + rr) / 2, y, (main ? 21 : 19) * dp, fg, CENTER, main ? bold : normal, rr - l - 24 * dp);
        else {
            float w = side.length() == 0 ? 0 : text(side, rr - 20 * dp, y, 15 * dp, main ? onAccent : muted, RIGHT, normal, (rr - l) * .45f);
            text(s, l + 20 * dp, y, 19 * dp, fg, LEFT, normal, rr - l - w - 52 * dp);
        }
        hit(l, t, rr, b, id, arg, false);
    }

    /** Ortalanmış içerik sütunu: sol kenar. */
    private float column(float most) {
        return Math.max(x0 + 20 * dp, (x0 + x1 - most * dp) / 2);
    }

    /** Kaydırılan sayfa başlar; içeriğin ilk y değerini döndürür. */
    private float page() {
        canvas.save();
        canvas.clipRect(-getWidth(), y0 + 60 * dp, 2 * getWidth(), getHeight());
        return y0 + 64 * dp - scroll;
    }

    private void endPage(float bottom, String name) {
        canvas.restore();
        scrollMax = Math.max(0, bottom + scroll - y1 + 16 * dp);
        paint.setColor(bg);
        canvas.drawRect(-getWidth(), 0, 2 * getWidth(), y0 + 60 * dp, paint);
        hit(-getWidth(), 0, 2 * getWidth(), y0 + 60 * dp, SWALLOW, 0, true);
        if (name == null) return;
        text(name, column(520) + 4 * dp, y0 + 32 * dp, 22 * dp, ink, LEFT, bold, x1 - x0 - 48 * dp);
    }

    private void picture(String key, String svg, float l, float t, float size) {
        if (t > getHeight() || t + size < 0) return;
        int px = Math.max(1, Math.round(size));
        Bitmap b = icons.get(key + px);
        if (b == null) {
            // Ekran boyu değiştikçe eskiler birikmesin
            if (icons.size() > games.length * 2 + 4) icons.clear();
            b = Game.draw(svg, px, bold);
            icons.put(key + px, b);
        }
        // Aynalanan yerde resim düz kalır
        canvas.save();
        if (rtl) canvas.scale(-1, 1, l + size / 2, 0);
        paint.setColor(0xFFFFFFFF);
        canvas.drawBitmap(b, Math.round(l), Math.round(t), paint);
        canvas.restore();
    }

    // --- ana ekran ---

    private void home() {
        float w = x1 - x0;
        boolean two = w > 700 * dp;
        float l = column(two ? 1000 : 520), rr = x0 + x1 - l, y = page(), gap = 10 * dp, cw = two ? (rr - l - gap) / 2 : rr - l;
        int many = old().size();
        box(l, y, rr, y + 50 * dp, 16 * dp, tile);
        for (int i = 0; i < 2; i++) {
            float a = l + (rr - l) * i / 2, b = l + (rr - l) * (i + 1) / 2;
            if (i == tab) box(a + 4 * dp, y + 4 * dp, b - 4 * dp, y + 46 * dp, 12 * dp, accent);
            else if (pressed(TAB, i)) box(a + 4 * dp, y + 4 * dp, b - 4 * dp, y + 46 * dp, 12 * dp, mix(tile, ink, .1f));
            text(t(i == 0 ? "games" : "apps"), (a + b) / 2, y + 25 * dp, 17 * dp, i == tab ? onAccent : ink, CENTER, i == tab ? bold : normal, b - a - 28 * dp);
            hit(a, y, b, y + 50 * dp, TAB, i, false);
        }
        y += 50 * dp + gap;
        if (total > 0) {
            float b = y + 58 * dp;
            box(l, y, rr, b, 16 * dp, tile);
            int at = Math.min(total, total - queue.size());
            text(t("update_all"), l + 20 * dp, y + 29 * dp, 19 * dp, ink, LEFT, normal, rr - l - 190 * dp);
            float p = pill(t("cancel"), rr, y + 29 * dp, false, true, CANCEL, 0);
            text(at + "/" + total, rr - 26 * dp - p, y + 29 * dp, 15 * dp, muted, RIGHT, normal, 0);
            y = b + gap;
        } else if (many > 1 && busy == null) {
            button(l, y, rr, y + 58 * dp, t("update_all"), "" + many, ALL, 0, true);
            y += 58 * dp + gap;
        }
        if (selfOld()) {
            row(-1, l, y, rr);
            y += 76 * dp + gap;
        }
        int n = 0;
        for (int i = 0; i < games.length; i++) if (games[i].app == (tab == 1)) {
            boolean right = two && n++ % 2 == 1;
            float x = right ? l + cw + gap : l;
            row(i, x, y, x + cw);
            if (!two || right) y += 76 * dp + gap;
            else if (n == count(tab)) y += 76 * dp + gap;
        }
        if (count(tab) == 0) {
            text(t("soon"), (l + rr) / 2, y + 70 * dp, 17 * dp, muted, CENTER, normal, rr - l);
            y += 140 * dp;
        }
        endPage(y - gap, null);
        text("Renstek Apps", l + 2 * dp, y0 + 32 * dp, 25 * dp, ink, LEFT, title, rr - l - 4 * dp);
    }

    private int count(int tab) {
        int n = 0;
        for (Game g : games) if (g.app == (tab == 1)) n++;
        return n;
    }

    /** Sağdaki küçük düğme; genişliğini döndürür. */
    private float pill(String s, float rr, float m, boolean main, boolean on, int id, int arg) {
        float most = 150 * dp, bw = Math.min(most, Math.max(92 * dp, width(s, 15 * dp, normal) + 26 * dp));
        int c = !on ? mix(tile, line, .5f) : main ? accent : bg;
        if (on && pressed(id, arg)) c = mix(c, ink, .12f);
        box(rr - 14 * dp - bw, m - 19 * dp, rr - 14 * dp, m + 19 * dp, 12 * dp, c);
        text(s, rr - 14 * dp - bw / 2, m, 15 * dp, !on ? muted : main ? onAccent : ink, CENTER, normal, bw - 16 * dp);
        if (on) hit(rr - 22 * dp - bw, m - 30 * dp, rr, m + 30 * dp, id, arg, false);
        return bw;
    }

    private void row(int i, float l, float y, float rr) {
        float b = y + 76 * dp, m = y + 38 * dp;
        if (b < y0 - 80 * dp || y > getHeight() + 80 * dp) return;
        Game g = i < 0 ? null : games[i];
        String id = g == null ? SELF : g.id;
        box(l, y, rr, b, 16 * dp, g != null && pressed(OPEN, i) ? mix(tile, ink, .1f) : tile);
        if (g != null) hit(l, y, rr, b, OPEN, i, false);
        picture(id, g == null ? selfIcon : g.icon, l + 12 * dp, y + 12 * dp, 52 * dp);
        int st = g == null ? Rules.UPDATE : state(g);
        boolean mineNow = id.equals(busy);
        float used = 0;
        if (mineNow) {
            if (total == 0) used = pill(t("cancel"), rr, m, false, true, CANCEL, 0);
        } else if (st != Rules.WAIT && st != Rules.SOON) {
            boolean on = busy == null && !queue.contains(id) || st == Rules.PLAY;
            used = pill(action(g, st), rr, m, st == Rules.UPDATE, on, ACT, i);
        }
        float tx = l + 78 * dp, tw = rr - tx - used - 28 * dp;
        text(name(id), tx, y + 28 * dp, 19 * dp, ink, LEFT, normal, tw);
        text(mineNow ? doing() : sub(g, st), tx, y + 52 * dp, 14 * dp, muted, LEFT, normal, tw);
        if (mineNow) bar(tx, y + 66 * dp, rr - 14 * dp);
    }

    private String action(Game g, int st) {
        return t(st == Rules.PLAY ? g.app ? "open" : "play" : st == Rules.INSTALL ? "install" : st == Rules.UPDATE ? "update" : st == Rules.FOREIGN ? "uninstall" : "retry");
    }

    private String doing() {
        return percent < 0 ? t("installing") : t("downloading") + " " + percent + "%";
    }

    /** Sürüm satırı: "Sürüm 0.2.2", güncelleme varsa "0.1.0 → 0.2.0". */
    private String sub(Game g, int st) {
        String now = g == null ? VERSION : have.containsKey(g.id) ? have.get(g.id).version : null;
        long v = latest(g == null ? SELF_REPO : g.repo);
        if (st == Rules.SOON) return t("soon");
        if (st == Rules.UPDATE && v > Rules.version(now)) return (rtl ? "\u200e" : "") + now + " → " + Rules.name(v);
        // Baştan yazılan oyunda numara küçülür; yalnızca yenisi yazılır
        if (st == Rules.UPDATE) now = null;
        if (now == null && v < 0) return "";
        return t("version") + " " + (now == null ? Rules.name(v) : now);
    }

    private void bar(float l, float y, float r) {
        box(l, y - 2 * dp, r, y + 2 * dp, 2 * dp, mix(tile, line, .7f));
        if (percent < 0) {
            // Kuruluyor: süresi bilinmez, gidip gelen parça
            float ph = SystemClock.uptimeMillis() % 1400 / 1400f, w = (r - l) * .3f;
            float x = l + (r - l - w) * (.5f - .5f * (float) Math.cos(2 * Math.PI * ph));
            box(x, y - 2 * dp, x + w, y + 2 * dp, 2 * dp, accent);
            more();
        } else if (percent > 0) box(l, y - 2 * dp, l + Math.max(4 * dp, (r - l) * percent / 100), y + 2 * dp, 2 * dp, accent);
    }

    private void note() {
        float w = Math.min(x1 - x0 - 40 * dp, width(note, 16 * dp, normal) + 40 * dp), c = (x0 + x1) / 2, b = y1 - 16 * dp;
        box(c - w / 2, b - 46 * dp, c + w / 2, b, 16 * dp, ink);
        text(note, c, b - 23 * dp, 16 * dp, bg, CENTER, normal, w - 32 * dp);
    }

    // --- oyun ayrıntısı ---

    private void detail() {
        int i = Arrays.asList(games).indexOf(game);
        boolean tr = turkish();
        float l = column(520), rr = x0 + x1 - l, y = page(), w = rr - l, gap = 10 * dp;
        int st = state(game);
        boolean now = game.id.equals(busy);
        float ah = paragraph(game.about(tr), 0, 0, w - 32 * dp, 16 * dp, 0, false);
        box(l, y, rr, y + 104 * dp + ah + 16 * dp, 16 * dp, tile);
        picture(game.id, game.icon, l + 16 * dp, y + 16 * dp, 72 * dp);
        text(game.name(tr), l + 106 * dp, y + 40 * dp, 24 * dp, ink, LEFT, bold, w - 122 * dp);
        text(sub(game, st), l + 106 * dp, y + 68 * dp, 15 * dp, muted, LEFT, normal, w - 122 * dp);
        paragraph(game.about(tr), l + 16 * dp, y + 104 * dp, w - 32 * dp, 16 * dp, ink, true);
        y += 120 * dp + ah + gap;
        float bh = 58 * dp;
        if (now) {
            box(l, y, rr, y + bh, 16 * dp, tile);
            float p = pill(t("cancel"), rr, y + bh / 2, false, true, CANCEL, 0);
            text(doing(), l + 20 * dp, y + 24 * dp, 17 * dp, ink, LEFT, normal, w - p - 54 * dp);
            bar(l + 20 * dp, y + 44 * dp, rr - p - 34 * dp);
            y += bh + gap;
        } else if (st == Rules.WAIT || st == Rules.SOON || busy != null && st != Rules.PLAY) {
            if (st != Rules.WAIT) {
                box(l, y, rr, y + bh, 16 * dp, mix(bg, tile, .5f));
                text(st == Rules.SOON ? t("soon") : action(game, st), (l + rr) / 2, y + bh / 2, 19 * dp, muted, CENTER, normal, w - 24 * dp);
                y += bh + gap;
            }
        } else {
            button(l, y, rr, y + bh, action(game, st), null, ACT, i, true);
            y += bh + gap;
        }
        if (st != Rules.WAIT && st != Rules.SOON && st != Rules.OFFLINE || now) {
            long v = latest(game.repo);
            button(l, y, rr, y + bh, t("changes"), v < 0 ? "" : Rules.name(v), NEWS, 0, false);
            y += bh + gap;
        }
        if (have.containsKey(game.id) && st != Rules.FOREIGN && busy == null) {
            // Onayı sistem sorar
            button(l, y, rr, y + bh, t("uninstall"), null, REMOVE, i, false);
            y += bh + gap;
        }
        if (game.shots.length > 0) y = shots(l, y, rr) + gap;
        String[][] f = game.features(tr);
        for (String[] s : f) {
            float h = paragraph(s[1], 0, 0, w - 32 * dp, 16 * dp, 0, false) + 58 * dp;
            if (y < getHeight() && y + h > 0) {
                box(l, y, rr, y + h, 16 * dp, tile);
                text(s[0], l + 16 * dp, y + 26 * dp, 18 * dp, ink, LEFT, bold, w - 32 * dp);
                paragraph(s[1], l + 16 * dp, y + 44 * dp, w - 32 * dp, 16 * dp, muted, true);
            }
            y += h + gap;
        }
        endPage(y - gap, game.name(tr));
    }

    private boolean wide(int i) {
        Bitmap b = shots.get(game.shots[i]);
        return b != null ? b.getWidth() > b.getHeight() : game.shots[i].contains("tablet");
    }

    /** Dik görüntüler yan yana, yataylar altlarında tam genişlikte. */
    private float shots(float l, float y, float rr) {
        int n = 0;
        for (int i = 0; i < game.shots.length; i++) if (!wide(i)) n++;
        float gap = 8 * dp, w = (rr - l - gap * (Math.max(3, n) - 1)) / Math.max(3, n), h = w * 1200 / 540, x = l;
        for (int i = 0; i < game.shots.length; i++) if (!wide(i)) {
            frame(i, x, y, w, h, 10 * dp);
            x += w + gap;
        }
        if (n > 0) y += h + gap;
        for (int i = 0; i < game.shots.length; i++) if (wide(i)) {
            frame(i, l, y, rr - l, (rr - l) * 800 / 1280, 16 * dp);
            y += (rr - l) * 800 / 1280 + gap;
        }
        return y - gap;
    }

    private final Path round = new Path();
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    private void frame(int i, float l, float t, float w, float h, float radius) {
        hit(l, t, l + w, t + h, SHOW, i, false);
        if (t > getHeight() || t + h < 0) return;
        box(l, t, l + w, t + h, radius, tile);
        Bitmap b = shots.get(game.shots[i]);
        if (b == null) return;
        rect.set(l, t, l + w, t + h);
        round.reset();
        round.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(round);
        if (rtl) canvas.scale(-1, 1, l + w / 2, 0);
        canvas.drawBitmap(b, null, rect, smooth);
        canvas.restore();
        // Açık zeminde beyaz görüntünün kenarı belli olsun
        frame(l, t, l + w, t + h, radius, Math.max(1, dp), mix(tile, line, .8f));
    }

    private void shot() {
        int n = game.shots.length;
        if (!shotDrag && shotAt != shotTo) {
            float d = shotTo - shotAt;
            shotAt = Math.abs(d) < .002f ? shotTo : shotAt + d * (1 - (float) Math.exp(-14 * dt));
            more();
        }
        float w = getWidth(), top = y0 + 12 * dp, bottom = y1 - 36 * dp;
        for (int i = 0; i < n; i++) {
            float off = (i - shotAt) * w * (rtl ? -1 : 1);
            if (Math.abs(off) >= w) continue;
            Bitmap b = shots.get(game.shots[i]);
            if (b == null) continue;
            float mw = x1 - x0 - 24 * dp, k = Math.min(mw / b.getWidth(), (bottom - top) / b.getHeight());
            float bw = b.getWidth() * k, bh = b.getHeight() * k, cx = (x0 + x1) / 2 + off, cy = (top + bottom) / 2;
            rect.set(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2);
            round.reset();
            round.addRoundRect(rect, 16 * dp, 16 * dp, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(round);
            canvas.drawBitmap(b, null, rect, smooth);
            canvas.restore();
        }
        for (int i = 0; i < n; i++) {
            float on = Math.max(0, 1 - Math.abs(i - shotAt));
            paint.setColor(mix(line, accent, on));
            canvas.drawCircle((x0 + x1) / 2 + (i - (n - 1) / 2f) * 16 * dp * (rtl ? -1 : 1), y1 - 18 * dp, 4 * dp, paint);
        }
    }

    // --- paneller ---

    private void sheet() {
        paint.setColor((int) (120 * ease(slide)) << 24);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        clearHits();
        mirror((x0 + x1) / 2);
        hit(-getWidth(), 0, 2 * getWidth(), getHeight(), CLOSE, 0, false);
        float w = Math.min(x1 - x0, 480 * dp), l = x0 + (x1 - x0 - w) / 2, r = l + w, pad = 20 * dp;
        String body = sheet == ASK ? t("permission") : sheet == FOREIGN ? t("foreign") : sheet == ERROR ? failure : null;
        int rows = sheet == PICK ? OPTIONS[pick] : 2;
        float extra = 44 * dp + (body == null ? 0 : paragraph(body, 0, 0, w - pad * 2 - 8 * dp, 16 * dp, 0, false) + 12 * dp);
        float full = y1 - y0 - 20 * dp, bh = Math.min(58 * dp, (full - extra - pad * 2) / rows - 10 * dp), step = bh + 10 * dp;
        float h = pad * 2 + extra + rows * step - 10 * dp, y = y1 - h + (1 - ease(slide)) * h * .6f;
        box(l, y, r, getHeight() + 40 * dp, 24 * dp, bg);
        hit(l, y, r, getHeight(), SWALLOW, 0, true);
        l += pad;
        r -= pad;
        y += pad;
        text(sheet == PICK ? t(SETTING[pick]) : name(sheet == ASK ? permit : sheet == FOREIGN ? foreign : failed), l + 4 * dp, y + 14 * dp, 20 * dp, ink, LEFT, bold, r - l);
        if (body != null) paragraph(body, l + 4 * dp, y + 38 * dp, w - pad * 2 - 8 * dp, 16 * dp, muted, true);
        y += extra;
        if (sheet == PICK) {
            for (int i = 0; i < rows; i++) {
                float yy = y + step * i;
                button(l, yy, r, yy + bh, t(SETTING[pick] + i), "", CHOOSE, i, false);
                if (i == set[pick]) icon(check, r - 28 * dp, yy + bh / 2, 24 * dp, mine);
            }
            return;
        }
        if (sheet == ASK) button(l, y, r, y + bh, t("allow"), null, ALLOW, 0, true);
        else if (sheet == FOREIGN) button(l, y, r, y + bh, t("uninstall"), null, REMOVE, -1, true);
        else button(l, y, r, y + bh, t("retry"), null, RETRY, 0, true);
        button(l, y + step, r, y + step + bh, t(sheet == ERROR ? "close" : "cancel"), null, CLOSE, 0, false);
    }

    // --- ayarlar (Sudoku ile aynı) ---

    private void settings() {
        float l = column(520), rr = x0 + x1 - l, y = page();
        int i = 0;
        for (int g = 0; g < GROUP.length; g++) {
            float rh = 54 * dp, b = y + rh * GROUP[g];
            box(l, y, rr, b, 16 * dp, tile);
            for (int k = 0; k < GROUP[g]; k++, i++) {
                float m = y + rh * (k + .5f);
                boolean dead = i == HAPTIC && !feel.canVibrate;
                if (k > 0) {
                    paint.setColor(mix(tile, line, .6f));
                    canvas.drawRect(l + 16 * dp, y + rh * k, rr - 16 * dp, y + rh * k + Math.max(1, dp * .7f), paint);
                }
                float side = 62 * dp;
                if (OPTIONS[i] != 0) side = text(i == LANG ? Text.LANGS[text.lang][1] : t(SETTING[i] + set[i]), rr - 16 * dp, m, 17 * dp, muted, RIGHT, normal, (rr - l) * .45f) + 30 * dp;
                else if (dead) side = text(t("noHaptic"), rr - 74 * dp, m, 14 * dp, muted, RIGHT, normal, (rr - l) * .35f) + 90 * dp;
                if (OPTIONS[i] == 0) toggle(rr - 16 * dp, m, set[i] == 1 && !dead, dead);
                text(t(SETTING[i]), l + 16 * dp, m, 17 * dp, dead ? muted : ink, LEFT, normal, rr - l - side - 24 * dp);
                hit(l, y + rh * k, rr, y + rh * (k + 1), ROW, i, false);
            }
            y = b + 10 * dp;
        }
        box(l, y, rr, y + 54 * dp, 16 * dp, pressed(NEWS, 1) ? mix(tile, ink, .1f) : tile);
        float vw = text(VERSION, rr - 16 * dp, y + 27 * dp, 17 * dp, muted, RIGHT, normal, 0);
        text(t("changes"), l + 16 * dp, y + 27 * dp, 17 * dp, ink, LEFT, normal, rr - l - vw - 48 * dp);
        hit(l, y, rr, y + 54 * dp, NEWS, 1, false);
        y += 64 * dp;
        y = Math.max(y + 20 * dp, y1 - 66 * dp - scroll);
        text("renstek", (l + rr) / 2, y + 12 * dp, 24 * dp, ORANGE, CENTER, title, 0);
        text(t("version") + " " + VERSION, (l + rr) / 2, y + 38 * dp, 13 * dp, muted, CENTER, normal, 0);
        endPage(y + 50 * dp, t("settings"));
    }

    private void languages() {
        show(LANGUAGES, true);
        shown = new int[Text.LANGS.length + 1];
        shown[0] = -1;
        shownCount = 1;
        int at = 0;
        // Telefonun gösteremediği diller listede yer almaz
        for (int i = 0; i < Text.LANGS.length; i++) if (readable(i)) {
            if (i == text.lang && !auto) at = shownCount;
            shown[shownCount++] = i;
        }
        scroll = scrollMax = Math.max(0, at * 54 * dp - (y1 - y0) / 3);
    }

    private int[] shown;
    private int shownCount;

    private void tongues() {
        float l = column(520), rr = x0 + x1 - l, y = page(), rh = 54 * dp;
        box(l, y, rr, y + rh * shownCount, 16 * dp, tile);
        for (int i = 0; i < shownCount; i++, y += rh) {
            // Klavye odağı ekranın biraz dışına da gidebilsin
            if (y + rh < y0 || y > getHeight() + rh) continue;
            int g = shown[i];
            boolean on = auto ? g < 0 : g == text.lang;
            float m = y + rh / 2;
            if (pressed(TONGUE, g)) box(l, y, rr, y + rh, 16 * dp, mix(tile, ink, .08f));
            if (i > 0) {
                paint.setColor(mix(tile, line, .6f));
                canvas.drawRect(l + 16 * dp, y, rr - 16 * dp, y + Math.max(1, dp * .7f), paint);
            }
            text(g < 0 ? t("mode0") : Text.LANGS[g][1], l + 16 * dp, m, 18 * dp, on ? mine : ink, LEFT, g < 0 ? normal : font(g), rr - l - 70 * dp);
            if (on) icon(check, rr - 28 * dp, m, 24 * dp, mine);
            hit(l, y, rr, y + rh, TONGUE, g, false);
        }
        endPage(y, t("language"));
    }

    private void toggle(float r, float y, boolean on, boolean dead) {
        float w = 46 * dp, h = 26 * dp;
        box(r - w, y - h / 2, r, y + h / 2, h / 2, dead ? line : on ? accent : mix(tile, muted, .75f));
        paint.setColor(dead ? mix(line, tile, .5f) : 0xFFFFFFFF);
        canvas.drawCircle(on ? r - h / 2 : r - w + h / 2, y, h / 2 - 3 * dp, paint);
    }
}
