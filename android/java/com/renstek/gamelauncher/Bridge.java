package com.renstek.gamelauncher;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * JavaScript'in çağırdığı sistem işleri. Hangi düğmenin görüneceği gibi kararlar ui/kurallar.js'te;
 * neyin indirilip kurulabileceğine dair güvenlik denetimleri burada, çünkü oyun listesi uzaktan gelir.
 */
final class Bridge {
    /** Yalnızca Renstek'in kalıcı anahtarıyla imzalı oyunlar kurulur (sertifikanın SHA-256 özeti). */
    private static final String CERT = "2f89ff40c7e83c87f71989040579b57cd29ae2870c57f2e844614ec967236dd7";
    private static final String GITHUB = "https://github.com/tunagirit/";
    private static final String CATALOG =
        "https://raw.githubusercontent.com/tunagirit/renstek-game-launcher/main/oyunlar.json";
    private static final int MAX_TEXT = 1 << 20;

    static volatile Bridge current;

    private final MainActivity act;
    private final WebView web;
    private final PackageManager pm;
    private final ExecutorService net = Executors.newFixedThreadPool(4);
    private final ExecutorService installs = Executors.newSingleThreadExecutor();

    // Aynı anda tek kurulum. İptal edilen kurulumun geç gelen sonuçları iş numarasıyla ayıklanır.
    private int job;
    private String pkg;
    private int session = -1;
    private HttpURLConnection download;
    private boolean visible;
    private Intent waiting;

    Bridge(MainActivity act, WebView web) {
        this.act = act;
        this.web = web;
        pm = act.getPackageManager();
        // Önceki açılıştan yarım kalan kurulumlar yer kaplamasın
        PackageInstaller pi = pm.getPackageInstaller();
        for (PackageInstaller.SessionInfo s : pi.getMySessions()) {
            abandon(s.getSessionId());
        }
        current = this;
    }

    void close() {
        if (current == this) {
            current = null;
        }
        cancel();
        net.shutdownNow();
        installs.shutdownNow();
    }

    void resumed(boolean on) {
        Intent i = null;
        synchronized (this) {
            visible = on;
            if (on) {
                i = waiting;
                waiting = null;
            }
        }
        if (i != null) {
            act.show(i);
        }
        if (on) {
            emit("dondu", "null");
        }
    }

    /** window.olay(ad, veri) */
    void emit(String name, String json) {
        act.runOnUiThread(() -> {
            if (!act.isDestroyed()) {
                web.evaluateJavascript("window.olay&&olay(" + JSONObject.quote(name) + "," + json + ")", null);
            }
        });
    }

    private void reply(int id, String value) {
        emit("yanit", "{\"id\":" + id + ",\"deger\":" + (value == null ? "null" : JSONObject.quote(value)) + "}");
    }

    // ---- JavaScript'in çağırdıkları ----

    @JavascriptInterface
    public String info() throws Exception {
        JSONObject o = new JSONObject();
        o.put("surum", pm.getPackageInfo(act.getPackageName(), 0).versionName);
        o.put("paket", act.getPackageName());
        o.put("dil", Locale.getDefault().getLanguage());
        o.put("koyu", act.isDark());
        o.put("tema", act.theme());
        try (InputStream in = act.getAssets().open("oyunlar.json")) {
            o.put("liste", text(in));
        }
        return o.toString();
    }

    /** ["paket"] → {"paket": {"surum": "0.1.1", "bizim": true}}; kurulu olmayan yazılmaz. */
    @JavascriptInterface
    public String installed(String packages) throws JSONException {
        JSONArray a = new JSONArray(packages);
        JSONObject out = new JSONObject();
        for (int i = 0; i < a.length(); i++) {
            String p = a.getString(i);
            try {
                PackageInfo x = pm.getPackageInfo(p, signFlag());
                out.put(p, new JSONObject().put("surum", x.versionName).put("bizim", ours(x)));
            } catch (PackageManager.NameNotFoundException e) {
                // kurulu değil
            }
        }
        return out.toString();
    }

    /** Güncel oyun listesi; ulaşılamazsa null döner. */
    @JavascriptInterface
    public void catalog(int id) {
        net.execute(() -> {
            String s = null;
            try {
                HttpURLConnection c = connect(CATALOG);
                try {
                    if (c.getResponseCode() == 200) {
                        s = text(c.getInputStream());
                    }
                } finally {
                    c.disconnect();
                }
            } catch (IOException e) {
                // null: gömülü ya da son bilinen liste kullanılır
            }
            reply(id, s);
        });
    }

    /**
     * Son yayının etiketi ("v0.1.1"), yayın yoksa "", ulaşılamazsa null. Yönlendirme adresinden okunur:
     * GitHub API'sinin saatte 60 istek sınırı, aynı IP'yi paylaşan mobil abonelerde çabuk dolar.
     */
    @JavascriptInterface
    public void latest(int id, String repo) {
        net.execute(() -> {
            String tag = null;
            try {
                HttpURLConnection c = connect("https://github.com/" + repo + "/releases/latest");
                try {
                    c.setInstanceFollowRedirects(false);
                    int code = c.getResponseCode();
                    String to = c.getHeaderField("Location");
                    if (code == 404) {
                        tag = "";
                    } else if (code / 100 == 3 && to != null) {
                        int k = to.indexOf("/releases/tag/");
                        tag = k < 0 ? "" : Uri.decode(to.substring(k + 14));
                    }
                } finally {
                    c.disconnect();
                }
            } catch (IOException e) {
                // null
            }
            reply(id, tag);
        });
    }

    /** "oto", "acik" ya da "koyu" */
    @JavascriptInterface
    public void theme(String mode) {
        act.runOnUiThread(() -> act.setThemeMode(mode));
    }

    /** Ayarlar açıkken geri tuşu uygulamadan çıkmaz, "geri" olayını gönderir. */
    @JavascriptInterface
    public void panel(boolean open) {
        act.runOnUiThread(() -> act.setPanel(open));
    }

    @JavascriptInterface
    public boolean open(String p) {
        Intent i = pm.getLaunchIntentForPackage(p);
        return i != null && act.show(i);
    }

    @JavascriptInterface
    public void uninstall(String p) {
        act.show(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + p)));
    }

    @JavascriptInterface
    public boolean canInstall() {
        return Build.VERSION.SDK_INT < 26 || pm.canRequestPackageInstalls();
    }

    /** İzin değişince Android launcher'ı kapatabilir; bu yüzden indirmeden önce istenir. */
    @JavascriptInterface
    public void allowInstalls() {
        act.show(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName())));
    }

    /** İndirir, denetler, sisteme kurdurur. Sonuçlar "kurulum" olayıyla gelir. */
    @JavascriptInterface
    public void install(String p, String url) {
        final int j;
        synchronized (this) {
            if (pkg != null) {
                return;
            }
            pkg = p;
            j = ++job;
        }
        installs.execute(() -> {
            File f = new File(act.getCacheDir(), "indirilen.apk");
            try {
                boolean ok = p.startsWith("com.renstek.") && url.startsWith(GITHUB);
                if (!ok) {
                    throw new Failure("guvenlik");
                }
                download(j, url, f);
                verify(p, f);
                commit(j, p, f);
            } catch (Failure e) {
                finish(j, e.getMessage());
            } catch (IOException e) {
                finish(j, "baglanti");
            } catch (RuntimeException e) {
                finish(j, "kurulum");
            } finally {
                f.delete();
            }
        });
    }

    @JavascriptInterface
    public void cancel() {
        int s;
        HttpURLConnection d;
        synchronized (this) {
            if (pkg == null) {
                return;
            }
            job++;
            pkg = null;
            waiting = null;
            s = session;
            session = -1;
            d = download;
            download = null;
        }
        if (s >= 0) {
            abandon(s);
        }
        if (d != null) {
            // Ağ bağlantısı arayüz iş parçacığında kapatılamaz
            new Thread(d::disconnect).start();
        }
    }

    // ---- Kurulum adımları ----

    /** Mesajı arayüzdeki hata kodudur. */
    private static final class Failure extends Exception {
        Failure(String code) {
            super(code);
        }
    }

    private synchronized boolean alive(int j) {
        return j == job && pkg != null;
    }

    private void progress(int j, String step, int pct) throws JSONException {
        String p;
        synchronized (this) {
            if (!alive(j)) {
                return;
            }
            p = pkg;
        }
        emit("kurulum", new JSONObject().put("paket", p).put("adim", step).put("yuzde", pct).toString());
    }

    private void finish(int j, String error) {
        String p;
        synchronized (this) {
            if (!alive(j)) {
                return;
            }
            p = pkg;
            pkg = null;
            session = -1;
            waiting = null;
        }
        try {
            emit("kurulum", new JSONObject().put("paket", p).put("adim", error == null ? "bitti" : "hata")
                .put("hata", error).toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void download(int j, String url, File to) throws IOException, Failure {
        HttpURLConnection c = connect(url);
        synchronized (this) {
            if (!alive(j)) {
                return;
            }
            download = c;
        }
        try {
            if (c.getResponseCode() != 200) {
                throw new Failure("yok");
            }
            // GitHub dosyayı kendi depolama adresine yönlendirir; https dışına çıkılmaz
            if (!"https".equals(c.getURL().getProtocol())) {
                throw new Failure("guvenlik");
            }
            long size = c.getContentLength(), done = 0;
            int shown = -1;
            byte[] b = new byte[64 * 1024];
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(to)) {
                for (int n; (n = in.read(b)) > 0; ) {
                    if (!alive(j)) {
                        return;
                    }
                    out.write(b, 0, n);
                    done += n;
                    int pct = size > 0 ? (int) (done * 100 / size) : 0;
                    if (pct != shown) {
                        shown = pct;
                        progress(j, "iniyor", pct);
                    }
                }
            }
            if (size > 0 && done != size) {
                throw new IOException("yarım indi");
            }
        } catch (JSONException e) {
            throw new IOException(e);
        } finally {
            synchronized (this) {
                if (download == c) {
                    download = null;
                }
            }
            c.disconnect();
        }
    }

    private void verify(String p, File f) throws Failure {
        if (!f.exists()) {
            return; // iptal edildi
        }
        PackageInfo x = pm.getPackageArchiveInfo(f.getPath(), signFlag());
        if (x != null && !ours(x)) {
            // Bazı sürümler dosyadan okurken yeni alanı boş bırakır
            x = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNATURES);
        }
        if (x == null) {
            throw new Failure("uyumsuz");
        }
        if (!p.equals(x.packageName) || !ours(x)) {
            throw new Failure("guvenlik");
        }
    }

    private void commit(int j, String p, File f) throws IOException, Failure {
        if (!alive(j)) {
            return;
        }
        PackageInstaller pi = pm.getPackageInstaller();
        PackageInstaller.SessionParams sp =
            new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(p);
        sp.setSize(f.length());
        if (Build.VERSION.SDK_INT >= 26) {
            sp.setInstallReason(PackageManager.INSTALL_REASON_USER);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int s;
        try {
            s = pi.createSession(sp);
        } catch (IOException e) {
            throw new Failure("yer");
        }
        synchronized (this) {
            if (alive(j)) {
                session = s;
            }
        }
        try (PackageInstaller.Session x = pi.openSession(s)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = x.openWrite("apk", 0, f.length())) {
                byte[] b = new byte[64 * 1024];
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                }
                x.fsync(out);
            }
            if (!alive(j)) {
                x.abandon();
                return;
            }
            progress(j, "kuruluyor", 100);
            Intent i = new Intent(act, InstallResult.class);
            // Sistem sonucu bu niyete ekler; bu yüzden değiştirilebilir olmalı
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            x.commit(PendingIntent.getBroadcast(act, s, i, flags).getIntentSender());
        } catch (IOException | JSONException e) {
            abandon(s);
            throw new Failure("yer");
        }
    }

    /** Ana iş parçacığında, InstallResult'tan gelir. */
    @SuppressWarnings("deprecation")
    void installResult(Intent i) {
        int j;
        synchronized (this) {
            if (session < 0 || i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -2) != session) {
                emit("dondu", "null"); // iptalden sonra gelen sonuç: yalnızca durumu yenile
                return;
            }
            j = job;
        }
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        switch (st) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION:
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                boolean now;
                synchronized (this) {
                    now = visible;
                    waiting = now ? null : ask;
                }
                if (now && (ask == null || !act.show(ask))) {
                    finish(j, "kurulum");
                }
                break;
            case PackageInstaller.STATUS_SUCCESS:
                finish(j, null);
                break;
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                finish(j, "vazgecildi");
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                finish(j, "yer");
                break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                finish(j, "cakisma");
                break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                finish(j, "uyumsuz");
                break;
            default:
                finish(j, "kurulum");
        }
    }

    private void abandon(int s) {
        try {
            pm.getPackageInstaller().abandonSession(s);
        } catch (RuntimeException e) {
            // zaten bitmiş
        }
    }

    // ---- Yardımcılar ----

    private static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(20_000);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "renstek-game-launcher");
        return c;
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) {
            o.write(b, 0, n);
            if (o.size() > MAX_TEXT) {
                throw new IOException("çok büyük");
            }
        }
        return o.toString("UTF-8");
    }

    @SuppressWarnings("deprecation")
    private static int signFlag() {
        return Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    }

    @SuppressWarnings("deprecation")
    private static boolean ours(PackageInfo x) {
        Signature[] s = x.signatures;
        if (Build.VERSION.SDK_INT >= 28 && x.signingInfo != null) {
            s = x.signingInfo.getApkContentsSigners();
        }
        if (s == null || s.length != 1) {
            return false;
        }
        try {
            StringBuilder h = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray())) {
                h.append(String.format(Locale.ROOT, "%02x", b));
            }
            return CERT.contentEquals(h);
        } catch (java.security.NoSuchAlgorithmException e) {
            return false;
        }
    }
}
