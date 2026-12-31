package com.renstek.gamelauncher;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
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
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * Ağ, imza denetimi, kurulum. Neyin indirilip kurulabileceğine dair güvenlik denetimleri burada, çünkü
 * oyun listesi uzaktan gelir. Sonuçlar Listener'a ana iş parçacığında iletilir.
 */
final class Installs {
    /** Yalnızca Renstek'in kalıcı anahtarıyla imzalı oyunlar kurulur (sertifikanın SHA-256 özeti). */
    private static final String CERT = "2f89ff40c7e83c87f71989040579b57cd29ae2870c57f2e844614ec967236dd7";
    private static final String GITHUB = "https://github.com/tunagirit/";
    private static final String CATALOG =
        "https://raw.githubusercontent.com/tunagirit/renstek-apps/main/oyunlar.json";
    private static final String IMAGES = "https://raw.githubusercontent.com/tunagirit/";
    private static final String RAW = "https://raw.githubusercontent.com/";
    private static final int MAX_TEXT = 1 << 20;
    private static final int MAX_IMAGE = 8 << 20;

    /** Hepsi ana iş parçacığında çağrılır. */
    interface Listener {
        /** Güncel oyun listesi; ulaşılamadıysa null. */
        void catalog(String json);

        /** Son yayının etiketi ("v0.1.1"), yayın yoksa "", ulaşılamadıysa null. */
        void latest(String repo, String tag);

        /** Açılamadıysa null. */
        void image(String url, Bitmap b);

        /** Değişiklik günlüğü (CHANGELOG.md); ulaşılamadıysa null. */
        void changes(String repo, boolean tr, String md);

        /** pct -1: sistem kuruyor. */
        void progress(String id, int pct);

        /** error null: kuruldu; değilse e_<error> metni ya da "cancel". */
        void finished(String id, String error);

        /** Ekrana dönüldü ya da kurulu uygulamalar değişmiş olabilir. */
        void back();
    }

    static final class Installed {
        String version;
        int code;
        boolean ours;
    }

    static volatile Installs current;

    Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final MainActivity act;
    private final PackageManager pm;
    /** Yalnızca eski Android'de dolu (Roots). */
    private final SSLSocketFactory tls;
    private final ExecutorService net = Executors.newFixedThreadPool(4);
    private final ExecutorService installs = Executors.newSingleThreadExecutor();

    // Aynı anda tek kurulum. İptal edilen kurulumun geç gelen sonuçları iş numarasıyla ayıklanır.
    private int job;
    private String pkg;
    private int session = -1;
    private HttpURLConnection download;
    private boolean visible;
    private Intent waiting;

    Installs(MainActivity act) {
        this.act = act;
        pm = act.getPackageManager();
        tls = Roots.factory(act);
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
            main.post(() -> listener.back());
        }
    }

    /** Kurulu değilse null. */
    @SuppressWarnings("deprecation")
    Installed installed(String p) {
        try {
            PackageInfo x = pm.getPackageInfo(p, signFlag());
            Installed i = new Installed();
            i.version = x.versionName == null ? "" : x.versionName;
            i.code = x.versionCode;
            i.ours = ours(x);
            return i;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Güncel oyun listesi; ulaşılamazsa null döner. */
    void catalog() {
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
            final String r = s;
            main.post(() -> listener.catalog(r));
        });
    }

    /**
     * Son yayının etiketi ("v0.1.1"), yayın yoksa "", ulaşılamazsa null. Yönlendirme adresinden okunur:
     * GitHub API'sinin saatte 60 istek sınırı, aynı IP'yi paylaşan mobil abonelerde çabuk dolar.
     */
    void latest(String repo) {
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
            final String r = tag;
            main.post(() -> listener.latest(repo, r));
        });
    }

    /** Ekran görüntüsü: saklanan hemen gösterilir, bir günden eskiyse ardından yenilenir. */
    void image(String url) {
        net.execute(() -> {
            if (!url.startsWith(IMAGES)) {
                main.post(() -> listener.image(url, null));
                return;
            }
            File dir = new File(act.getCacheDir(), "resim");
            File f = new File(dir, url.substring(IMAGES.length()).replace('/', '_'));
            boolean shown = f.exists() && show(url, f);
            if (shown && System.currentTimeMillis() - f.lastModified() < 24 * 3600_000L) {
                return;
            }
            File part = null;
            try {
                dir.mkdirs();
                part = File.createTempFile("indir", null, dir);
                fetchImage(url, part);
                if (part.renameTo(f) && show(url, f)) {
                    return;
                }
            } catch (IOException e) {
                // aşağıda bildirilir
            } finally {
                if (part != null) {
                    part.delete();
                }
            }
            if (!shown) {
                main.post(() -> listener.image(url, null));
            }
        });
    }

    /** Değişiklik günlüğü: saklanan hemen gösterilir, ardından yenilenir. Türkçe dışında İngilizcesi istenir. */
    void changes(String repo, boolean tr) {
        net.execute(() -> {
            File dir = new File(act.getCacheDir(), "gunluk");
            File f = new File(dir, repo.replace('/', '_') + (tr ? ".tr" : ".en"));
            boolean shown = false;
            try (InputStream in = new FileInputStream(f)) {
                String s = text(in);
                main.post(() -> listener.changes(repo, tr, s));
                shown = true;
            } catch (IOException e) {
                // daha önce indirilmemiş
            }
            String s = null;
            try {
                s = tr ? null : read(RAW + repo + "/main/CHANGELOG.en.md");
                if (s == null) {
                    s = read(RAW + repo + "/main/CHANGELOG.md");
                }
                if (s != null) {
                    dir.mkdirs();
                    File part = File.createTempFile("indir", null, dir);
                    try (OutputStream out = new FileOutputStream(part)) {
                        out.write(s.getBytes("UTF-8"));
                    }
                    if (!part.renameTo(f)) {
                        part.delete();
                    }
                }
            } catch (IOException e) {
                // saklanan ya da null
            }
            if (s != null || !shown) {
                final String r = s;
                main.post(() -> listener.changes(repo, tr, r));
            }
        });
    }

    /** Dosya yoksa null. */
    private String read(String url) throws IOException {
        HttpURLConnection c = connect(url);
        try {
            int code = c.getResponseCode();
            if (code != 200 && code != 404) {
                throw new IOException("yanıt " + code);
            }
            return code == 200 ? text(c.getInputStream()) : null;
        } finally {
            c.disconnect();
        }
    }

    private void fetchImage(String url, File to) throws IOException {
        HttpURLConnection c = connect(url);
        try (OutputStream out = new FileOutputStream(to)) {
            if (c.getResponseCode() != 200) {
                throw new IOException("resim yok");
            }
            InputStream in = c.getInputStream();
            byte[] b = new byte[32 * 1024];
            for (int n, all = 0; (n = in.read(b)) > 0; ) {
                all += n;
                if (all > MAX_IMAGE) {
                    throw new IOException("çok büyük");
                }
                out.write(b, 0, n);
            }
        } finally {
            c.disconnect();
        }
    }

    private boolean show(String url, File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int side = Math.max(o.outWidth, o.outHeight);
        o.inJustDecodeBounds = false;
        // Eski telefonlarda dokunun kenarı en çok 2048 olabilir
        for (o.inSampleSize = 1; side / o.inSampleSize > 2048; o.inSampleSize *= 2) { }
        Bitmap m = BitmapFactory.decodeFile(f.getPath(), o);
        if (m == null) {
            f.delete();
            return false;
        }
        final Bitmap r = m;
        main.post(() -> listener.image(url, r));
        return true;
    }

    void open(String p) {
        Intent i = pm.getLaunchIntentForPackage(p);
        if (i != null) {
            act.show(i);
        }
    }

    void uninstall(String p) {
        act.show(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + p)));
    }

    boolean canInstall() {
        return Build.VERSION.SDK_INT < 26 || pm.canRequestPackageInstalls();
    }

    /** İzin değişince Android launcher'ı kapatabilir; bu yüzden indirmeden önce istenir. */
    void allowInstalls() {
        act.show(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName())));
    }

    /** İndirir, denetler, sisteme kurdurur. Sonuçlar "kurulum" olayıyla gelir. */
    void install(String p, String url) {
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
                    throw new Failure("security");
                }
                download(j, url, f);
                verify(p, f);
                commit(j, p, f);
            } catch (Failure e) {
                finish(j, e.getMessage());
            } catch (IOException e) {
                finish(j, "net");
            } catch (RuntimeException e) {
                finish(j, "install");
            } finally {
                f.delete();
            }
        });
    }

    void cancel() {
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
            // Ağ bağlantısı ana iş parçacığında kapatılamaz
            new Thread(d::disconnect).start();
        }
    }

    // ---- Kurulum adımları ----

    /** Mesajı dil dosyalarındaki e_… anahtarının sonudur. */
    private static final class Failure extends Exception {
        Failure(String code) {
            super(code);
        }
    }

    private synchronized boolean alive(int j) {
        return j == job && pkg != null;
    }

    private void progress(int j, int pct) {
        final String p;
        synchronized (this) {
            if (!alive(j)) {
                return;
            }
            p = pkg;
        }
        main.post(() -> listener.progress(p, pct));
    }

    private void finish(int j, String error) {
        final String p;
        synchronized (this) {
            if (!alive(j)) {
                return;
            }
            p = pkg;
            pkg = null;
            session = -1;
            waiting = null;
        }
        main.post(() -> listener.finished(p, error));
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
                throw new Failure("install");
            }
            // GitHub dosyayı kendi depolama adresine yönlendirir; https dışına çıkılmaz
            if (!"https".equals(c.getURL().getProtocol())) {
                throw new Failure("security");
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
                        progress(j, pct);
                    }
                }
            }
            if (size > 0 && done != size) {
                throw new IOException("yarım indi");
            }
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
            throw new Failure("incompatible");
        }
        if (!p.equals(x.packageName) || !ours(x)) {
            throw new Failure("security");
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
            throw new Failure("space");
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
            progress(j, -1);
            Intent i = new Intent(act, InstallResult.class);
            // Sistem sonucu bu niyete ekler; bu yüzden değiştirilebilir olmalı
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            x.commit(PendingIntent.getBroadcast(act, s, i, flags).getIntentSender());
        } catch (IOException e) {
            abandon(s);
            throw new Failure("space");
        }
    }

    /** Ana iş parçacığında, InstallResult'tan gelir. */
    @SuppressWarnings("deprecation")
    void installResult(Intent i) {
        int j;
        synchronized (this) {
            if (session < 0 || i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -2) != session) {
                main.post(() -> listener.back()); // iptalden sonra gelen sonuç: yalnızca durumu yenile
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
                    finish(j, "install");
                }
                break;
            case PackageInstaller.STATUS_SUCCESS:
                finish(j, null);
                break;
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                finish(j, "cancel");
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                finish(j, "space");
                break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                finish(j, "install");
                break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                finish(j, "incompatible");
                break;
            default:
                finish(j, "install");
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

    private HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        if (tls != null && c instanceof HttpsURLConnection) {
            ((HttpsURLConnection) c).setSSLSocketFactory(tls);
        }
        c.setConnectTimeout(15_000);
        c.setReadTimeout(20_000);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "renstek-apps");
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
