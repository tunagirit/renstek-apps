package com.renstek.gamelauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Android 1.1–4.4 için ağ ve kurulum. Bu telefonlar GitHub'ın istediği TLS 1.2'yi kuramaz; her şey renstek.com'dan
 * (kaynak/site/renstek-legacy.php) şifresiz gelir. Yola güvenilmediği için paket, kurulumdan önce Seal ile denetlenir.
 */
final class Installs {
    private static final String SITE = "http://renstek.com/renstek-legacy.php?is=";
    private static final String IMAGES = "https://raw.githubusercontent.com/tunagirit/";
    private static final String FILE = "indirilen.apk";
    private static final int MAX_TEXT = 1 << 20, MAX_IMAGE = 8 << 20, MAX_APK = 40 << 20;

    /** Hepsi ana iş parçacığında çağrılır; anlamları asıl Installs ile aynıdır. */
    interface Listener {
        void catalog(String json);

        void latest(String repo, String tag);

        void image(String url, Bitmap b);

        void changes(String repo, boolean tr, String md);

        void progress(String id, int pct);

        void finished(String id, String error);

        void back();
    }

    static final class Installed {
        String version;
        int code;
        boolean ours;
    }

    private static final class Failure extends Exception {
        Failure(String code) {
            super(code);
        }
    }

    Listener listener;
    private final Handler main = new Handler();
    private final MainActivity act;
    private final PackageManager pm;
    private final ExecutorService net = Executors.newFixedThreadPool(2);
    private final ExecutorService installs = Executors.newSingleThreadExecutor();
    /** Son denetimde gelen sürümler; siteye ulaşılamadıysa null. */
    private HashMap<String, String> tags;
    private final int side;

    private int job;
    private String pkg;
    /** Sistemin kurulum ekranı açıldı: dönüşte sonuca bakılır. */
    private boolean asked, visible;
    private int wanted;
    private Intent waiting;
    private HttpURLConnection download;

    Installs(MainActivity act) {
        this.act = act;
        pm = act.getPackageManager();
        // Android 2.2 öncesinde kapanmış bağlantı yeniden kullanılmaya çalışılır
        System.setProperty("http.keepAlive", "false");
        side = Math.max(act.getResources().getDisplayMetrics().widthPixels, act.getResources().getDisplayMetrics().heightPixels);
        act.deleteFile(FILE);
    }

    void close() {
        cancel();
        net.shutdownNow();
        installs.shutdownNow();
    }

    void resumed(boolean on) {
        Intent i = null;
        int j = -1;
        synchronized (this) {
            visible = on;
            if (on && waiting != null) {
                i = waiting;
                waiting = null;
            } else if (on && asked) j = job;
        }
        if (i != null) ask(i);
        if (!on) return;
        if (j >= 0) {
            // Eski Android sonucu bildirmez: paketin numarasına bakılır
            Installed x = installed(pkg);
            finish(j, x != null && x.ours && x.code == wanted ? null : "cancel");
        }
        main.post(new Runnable() {
            public void run() {
                listener.back();
            }
        });
    }

    Installed installed(String p) {
        try {
            PackageInfo x = pm.getPackageInfo(p, PackageManager.GET_SIGNATURES);
            Installed i = new Installed();
            i.version = x.versionName == null ? "" : x.versionName;
            i.code = x.versionCode;
            Signature[] s = x.signatures;
            i.ours = s != null && s.length == 1 && Seal.ours(s[0].toByteArray());
            return i;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    void catalog() {
        net.execute(new Runnable() {
            public void run() {
                final String s = read("liste");
                String v = s == null ? null : read("surum");
                HashMap<String, String> m = null;
                if (v != null) {
                    m = new HashMap<String, String>();
                    for (String l : v.split("\n")) {
                        int k = l.indexOf(' ');
                        if (k > 0) m.put(l.substring(0, k), l.substring(k + 1).trim());
                    }
                }
                final HashMap<String, String> r = m;
                main.post(new Runnable() {
                    public void run() {
                        tags = r;
                        listener.catalog(s);
                    }
                });
            }
        });
    }

    void latest(final String repo) {
        main.post(new Runnable() {
            public void run() {
                listener.latest(repo, tags == null ? null : tags.containsKey(repo) ? tags.get(repo) : "");
            }
        });
    }

    private static String name(String repo) {
        return Uri.encode(repo.substring(repo.indexOf('/') + 1));
    }

    void image(final String url) {
        net.execute(new Runnable() {
            public void run() {
                File f = null;
                boolean shown = false;
                if (url.startsWith(IMAGES)) {
                    String rest = url.substring(IMAGES.length());
                    int k = rest.indexOf("/main/");
                    f = new File(act.getCacheDir(), "resim_" + rest.replace('/', '_'));
                    shown = f.exists() && show(url, f);
                    if (shown && System.currentTimeMillis() - f.lastModified() < 24 * 3600000L) return;
                    File part = new File(act.getCacheDir(), "indir_" + Thread.currentThread().getId());
                    try {
                        fetch(SITE + "resim&repo=" + Uri.encode(rest.substring(0, k)) + "&yol=" + Uri.encode(rest.substring(k + 6)), part, MAX_IMAGE);
                        f.delete();
                        if (part.renameTo(f) && show(url, f)) return;
                    } catch (IOException e) {
                        // aşağıda bildirilir
                    } finally {
                        part.delete();
                    }
                }
                if (!shown) post(url, null);
            }
        });
    }

    private void post(final String url, final Bitmap b) {
        main.post(new Runnable() {
            public void run() {
                listener.image(url, b);
            }
        });
    }

    /** Bellek dar: görüntü ekranda gerekenden büyük açılmaz. */
    private boolean show(String url, File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int big = Math.max(o.outWidth, o.outHeight);
            o.inJustDecodeBounds = false;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            for (o.inSampleSize = 1; big / o.inSampleSize > Math.min(1300, side * 5 / 4); ) o.inSampleSize *= 2;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) {
                f.delete();
                return false;
            }
            post(url, b);
            return true;
        } catch (OutOfMemoryError e) {
            return false;
        }
    }

    void changes(final String repo, final boolean tr) {
        net.execute(new Runnable() {
            public void run() {
                File f = new File(act.getCacheDir(), "gunluk_" + repo.replace('/', '_') + (tr ? ".tr" : ".en"));
                boolean shown = false;
                try {
                    InputStream in = new FileInputStream(f);
                    try {
                        report(repo, tr, text(in));
                    } finally {
                        in.close();
                    }
                    shown = true;
                } catch (IOException e) {
                    // daha önce indirilmemiş
                }
                String s = read("gunluk&repo=" + name(repo) + "&dil=" + (tr ? "tr" : "en"));
                if (s != null) {
                    try {
                        OutputStream out = new FileOutputStream(f);
                        try {
                            out.write(s.getBytes("UTF-8"));
                        } finally {
                            out.close();
                        }
                    } catch (IOException e) {
                        f.delete();
                    }
                }
                if (s != null || !shown) report(repo, tr, s);
            }
        });
    }

    private void report(final String repo, final boolean tr, final String s) {
        main.post(new Runnable() {
            public void run() {
                listener.changes(repo, tr, s);
            }
        });
    }

    void open(String p) {
        Intent i = Modern.SDK >= 3 ? Modern.launch(pm, p) : null;
        if (i == null) i = new Intent(Intent.ACTION_MAIN).setClassName(p, p + ".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        act.show(i);
    }

    void uninstall(String p) {
        act.show(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + p)));
    }

    /** İzni eski Android'in kendi kurulum ekranı sorar. */
    boolean canInstall() {
        return true;
    }

    void allowInstalls() {
    }

    /** url: .../releases/download/v0.1.0/renstek-x-0.1.0.apk; buradan yalnızca repo ve sürüm alınır. */
    void install(final String p, String url) {
        final int j;
        synchronized (this) {
            if (pkg != null) return;
            pkg = p;
            j = ++job;
        }
        String[] u = url.split("/");
        final String repo = u[4], version = u[7].substring(1);
        installs.execute(new Runnable() {
            public void run() {
                try {
                    if (!p.startsWith("com.renstek.")) throw new Failure("security");
                    fetchApk(j, SITE + "paket&repo=" + Uri.encode(repo) + "&surum=" + Uri.encode(version));
                    if (!alive(j)) return;
                    File f = act.getFileStreamPath(FILE);
                    if (!Seal.genuine(f)) throw new Failure("security");
                    PackageInfo x = pm.getPackageArchiveInfo(f.getPath(), 0);
                    if (x == null) throw new Failure("incompatible");
                    Installed was = installed(p);
                    // Ağdaki biri eski ve imzalı bir paketi yeniymiş gibi veremesin
                    if (!p.equals(x.packageName) || !version.equals(x.versionName) || was != null && was.ours && x.versionCode < was.code) throw new Failure("security");
                    ready(j, x.versionCode, f);
                } catch (Failure e) {
                    finish(j, e.getMessage());
                } catch (IOException e) {
                    finish(j, "net");
                } catch (RuntimeException e) {
                    finish(j, "install");
                }
            }
        });
    }

    private void ready(final int j, int code, File f) {
        final Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
        synchronized (this) {
            if (!alive(j)) return;
            wanted = code;
        }
        progress(j, -1);
        main.post(new Runnable() {
            public void run() {
                synchronized (Installs.this) {
                    if (!alive(j)) return;
                    if (!visible) {
                        waiting = i;
                        return;
                    }
                }
                ask(i);
            }
        });
    }

    private void ask(Intent i) {
        int j;
        synchronized (this) {
            asked = true;
            j = job;
        }
        if (!act.show(i)) finish(j, "install");
    }

    void cancel() {
        final HttpURLConnection d;
        synchronized (this) {
            if (pkg == null) return;
            job++;
            pkg = null;
            asked = false;
            waiting = null;
            d = download;
            download = null;
        }
        if (d != null) new Thread() {
            public void run() {
                d.disconnect();
            }
        }.start();
    }

    private synchronized boolean alive(int j) {
        return j == job && pkg != null;
    }

    private void progress(int j, final int pct) {
        final String p;
        synchronized (this) {
            if (!alive(j)) return;
            p = pkg;
        }
        main.post(new Runnable() {
            public void run() {
                listener.progress(p, pct);
            }
        });
    }

    private void finish(int j, final String error) {
        final String p;
        synchronized (this) {
            if (!alive(j)) return;
            p = pkg;
            pkg = null;
            asked = false;
            waiting = null;
        }
        act.deleteFile(FILE);
        main.post(new Runnable() {
            public void run() {
                listener.finished(p, error);
            }
        });
    }

    // ---- Ağ ----

    private void fetchApk(int j, String url) throws IOException, Failure {
        HttpURLConnection c = connect(url);
        synchronized (this) {
            if (!alive(j)) return;
            download = c;
        }
        try {
            if (c.getResponseCode() != 200) throw new IOException("yanıt");
            // Kurulum ekranı başka bir uygulamadır, dosyayı okuyabilmeli
            OutputStream out;
            try {
                out = act.openFileOutput(FILE, Context.MODE_WORLD_READABLE);
            } catch (IOException e) {
                throw new Failure("space");
            }
            int size = c.getContentLength(), done = 0, shown = -1;
            byte[] b = new byte[16 * 1024];
            InputStream in = c.getInputStream();
            try {
                for (int n; (n = in.read(b)) > 0; ) {
                    if (!alive(j)) return;
                    try {
                        out.write(b, 0, n);
                    } catch (IOException e) {
                        throw new Failure("space");
                    }
                    done += n;
                    if (done > MAX_APK) throw new Failure("security");
                    int pct = size > 0 ? (int) (done * 100L / size) : 0;
                    if (pct != shown) progress(j, shown = pct);
                }
            } finally {
                out.close();
                in.close();
            }
            if (size > 0 && done != size) throw new IOException("yarım indi");
        } finally {
            synchronized (this) {
                if (download == c) download = null;
            }
            c.disconnect();
        }
    }

    private void fetch(String url, File to, int most) throws IOException {
        HttpURLConnection c = connect(url);
        try {
            if (c.getResponseCode() != 200) throw new IOException("yanıt");
            int size = c.getContentLength(), done = 0;
            InputStream in = c.getInputStream();
            OutputStream out = new FileOutputStream(to);
            try {
                byte[] b = new byte[16 * 1024];
                for (int n; (n = in.read(b)) > 0; ) {
                    done += n;
                    if (done > most) throw new IOException("çok büyük");
                    out.write(b, 0, n);
                }
            } finally {
                out.close();
                in.close();
            }
            if (size > 0 && done != size) throw new IOException("yarım indi");
        } finally {
            c.disconnect();
        }
    }

    /** Ulaşılamazsa null. */
    private String read(String what) {
        try {
            HttpURLConnection c = connect(SITE + what);
            try {
                return c.getResponseCode() == 200 ? text(c.getInputStream()) : null;
            } finally {
                c.disconnect();
            }
        } catch (IOException e) {
            return null;
        } catch (RuntimeException e) {
            // Eski ağ kodu bozuk yanıtta böyle düşebilir
            return null;
        }
    }

    private static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "renstek-apps-legacy");
        // Sıkıştırılmış yanıtta boy tutmaz
        c.setRequestProperty("Accept-Encoding", "identity");
        return c;
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) {
            o.write(b, 0, n);
            if (o.size() > MAX_TEXT) throw new IOException("çok büyük");
        }
        return o.toString("UTF-8");
    }
}
