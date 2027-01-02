package com.renstek.gamelauncher;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * İndirilen paketin her dosyası Renstek'in kalıcı anahtarıyla mı imzalı? Android 4'ten önce sistem, kurulmamış paketin
 * imzasını söylemez; bu yüzden burada denetlenir. Android'den bağımsız (test/SealTest).
 */
final class Seal {
    private static final String CERT = "2f89ff40c7e83c87f71989040579b57cd29ae2870c57f2e844614ec967236dd7";

    static boolean ours(byte[] cert) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(cert);
            StringBuffer h = new StringBuffer();
            for (int i = 0; i < d.length; i++) h.append(Character.forDigit(d[i] >> 4 & 15, 16)).append(Character.forDigit(d[i] & 15, 16));
            return CERT.equals(h.toString());
        } catch (java.security.NoSuchAlgorithmException e) {
            return false;
        }
    }

    static boolean genuine(File f) {
        try {
            int all = entries(f), seen = 0, signed = 0;
            if (all <= 0) return false;
            JarFile j = new JarFile(f, true);
            try {
                byte[] b = new byte[16 * 1024];
                for (Enumeration<JarEntry> e = j.entries(); e.hasMoreElements(); ) {
                    JarEntry x = e.nextElement();
                    seen++;
                    if (x.isDirectory()) return false;
                    InputStream in = j.getInputStream(x);
                    try {
                        // Özet, dosya sonuna kadar okununca karşılaştırılır
                        while (in.read(b) > 0) { }
                    } finally {
                        in.close();
                    }
                    if (signature(x.getName())) continue;
                    Certificate[] c = x.getCertificates();
                    if (c == null || c.length != 1 || !ours(c[0].getEncoded())) return false;
                    signed++;
                }
            } finally {
                j.close();
            }
            return seen == all && signed > 0;
        } catch (IOException e) {
            return false;
        } catch (RuntimeException e) {
            return false; // SecurityException: içerik imzayla uyuşmuyor
        } catch (java.security.cert.CertificateException e) {
            return false;
        }
    }

    /** İmzanın kendi dosyaları imzasızdır. */
    private static boolean signature(String n) {
        return n.equals("META-INF/MANIFEST.MF") || n.startsWith("META-INF/") && n.indexOf('/', 9) < 0 && (n.endsWith(".SF") || n.endsWith(".RSA"));
    }

    /**
     * Arşivdeki dosya sayısı; biçim olağan dışıysa -1. Eski Android'de aynı adı iki kez taşıyan arşivde imza birine bakılıp
     * öteki çalıştırılabiliyordu; böyle bir paket hiç açılmaz.
     */
    private static int entries(File f) throws IOException {
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            long len = r.length();
            if (len < 22 || len > 40 << 20) return -1;
            // Bizim paketlerde arşiv notu yoktur: son kayıt dosyanın tam sonundadır
            byte[] e = new byte[22];
            r.seek(len - 22);
            r.readFully(e);
            if (num(e, 0, 4) != 0x06054b50 || num(e, 20, 2) != 0) return -1;
            int n = (int) num(e, 10, 2);
            long size = num(e, 12, 4), at = num(e, 16, 4);
            if (size > 4 << 20 || at + size != len - 22) return -1;
            byte[] d = new byte[(int) size];
            r.seek(at);
            r.readFully(d);
            HashSet<String> names = new HashSet<String>();
            int p = 0;
            for (int i = 0; i < n; i++) {
                if (p + 46 > d.length || num(d, p, 4) != 0x02014b50) return -1;
                int a = (int) num(d, p + 28, 2), x = (int) num(d, p + 30, 2), c = (int) num(d, p + 32, 2);
                long local = num(d, p + 42, 4);
                if (a == 0 || a > 0x7fff || x > 0x7fff || c != 0 || p + 46 + a + x > d.length || local + 30 + a > at) return -1;
                String s = new String(d, p + 46, a, "UTF-8");
                if (s.indexOf('\0') >= 0 || !names.add(s)) return -1;
                // Dosyanın önündeki kayıt dizindekiyle aynı olmalı
                byte[] h = new byte[30 + a];
                r.seek(local);
                r.readFully(h);
                if (num(h, 0, 4) != 0x04034b50 || num(h, 26, 2) != a || num(h, 28, 2) > 0x7fff || !s.equals(new String(h, 30, a, "UTF-8"))) return -1;
                p += 46 + a + x;
            }
            return p == d.length ? n : -1;
        } finally {
            r.close();
        }
    }

    private static long num(byte[] b, int at, int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) v = v << 8 | b[at + i] & 255;
        return v;
    }

    private Seal() {
    }
}
