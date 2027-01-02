package com.renstek.gamelauncher;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** SealTest <bizim legacy paketlerin klasörü> <başka imzalı apk>: bizimkiler geçer, değiştirilmiş ve yabancı olan geçmez. */
public class SealTest {
    static void is(boolean ok, String s) {
        if (!ok) throw new AssertionError(s);
    }

    static boolean with(byte[] b) throws Exception {
        File f = File.createTempFile("seal", ".apk");
        Files.write(f.toPath(), b);
        try {
            return Seal.genuine(f);
        } finally {
            f.delete();
        }
    }

    static int find(byte[] b, String s, int from) {
        byte[] k = s.getBytes(StandardCharsets.UTF_8);
        for (int i = from; i + k.length <= b.length; i++) if (Arrays.equals(Arrays.copyOfRange(b, i, i + k.length), k)) return i;
        return -1;
    }

    public static void main(String[] a) throws Exception {
        int n = 0;
        byte[] one = null;
        for (File f : new File(a[0]).listFiles()) if (f.getName().endsWith("-legacy.apk")) {
            is(Seal.genuine(f), f.getName());
            if (one == null || f.length() < one.length) one = Files.readAllBytes(f.toPath());
            n++;
        }
        is(n > 0, "paket yok");
        is(!Seal.genuine(new File(a[1])), "yabancı imza");
        // Her bölgede tek bayt değişsin
        int caught = 0, tries = 60, end = one.length - 22;
        for (int i = 0; i < tries; i++) {
            byte[] b = one.clone();
            int at = find(b, "classes.dex", 0) + 11 + 64 + i * 500;
            b[at] ^= 1;
            if (!with(b)) caught++;
        }
        is(caught == tries, "değişen içerik " + caught);
        is(!with(Arrays.copyOf(one, one.length - 500)), "yarım dosya");
        byte[] tail = Arrays.copyOf(one, one.length + 4);
        is(!with(tail), "sona eklenen");
        // Aynı ad iki kez: dizindeki bir ad öbürüne benzetilir
        byte[] twin = one.clone();
        int cd = (int) ((twin[end + 16] & 255) | (twin[end + 17] & 255) << 8 | (twin[end + 18] & 255) << 16 | (twin[end + 19] & 255) << 24);
        int p = find(twin, "assets/az.txt", cd);
        twin[p + 8] = 'f';
        is(!with(twin), "çift ad");
        // İmzasız arşiv
        File z = File.createTempFile("seal", ".apk");
        try (ZipOutputStream o = new ZipOutputStream(Files.newOutputStream(z.toPath()))) {
            o.putNextEntry(new ZipEntry("classes.dex"));
            o.write(1);
        }
        is(!Seal.genuine(z), "imzasız");
        z.delete();
        System.out.println("imza denetimi temiz: " + n + " paket geçti, bozulanların hepsi yakalandı");
    }
}
