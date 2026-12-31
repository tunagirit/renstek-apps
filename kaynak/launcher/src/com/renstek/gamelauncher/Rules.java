package com.renstek.gamelauncher;

import java.util.ArrayList;

/** Sürüm ve düğme kuralları; Android'den bağımsız (test/RulesTest). */
final class Rules {
    /** Son yayın hakkında bilinen; diğer değerler version() sonucudur. */
    static final long ASKING = -1, FAILED = -2, NONE = -3;
    /** Düğme durumu. */
    static final int WAIT = 0, OFFLINE = 1, SOON = 2, INSTALL = 3, PLAY = 4, UPDATE = 5, FOREIGN = 6;

    /** "v0.1.10" → karşılaştırılabilir sayı; sürüm değilse NONE. */
    static long version(String s) {
        if (s.startsWith("v")) s = s.substring(1);
        String[] p = s.split("\\.", -1);
        if (p.length != 3) return NONE;
        long r = 0;
        for (String x : p) {
            if (x.length() == 0 || x.length() > 6) return NONE;
            for (int i = 0; i < x.length(); i++) if (x.charAt(i) < '0' || x.charAt(i) > '9') return NONE;
            r = r * 1000000 + Integer.parseInt(x);
        }
        return r;
    }

    static String name(long v) {
        return v / 1000000000000L + "." + v / 1000000 % 1000000 + "." + v % 1000000;
    }

    /** installed: kurulu sürümün adı, yoksa null. floor: iç numarası bundan küçükse eski kuşaktır, adı büyük olsa da güncellenir. */
    static int state(String installed, int code, boolean ours, int floor, long latest) {
        if (installed == null) return latest >= 0 ? INSTALL : latest == NONE ? SOON : latest == FAILED ? OFFLINE : WAIT;
        if (!ours) return FOREIGN;
        long now = version(installed);
        return latest >= 0 && (code < floor || now >= 0 && latest > now) ? UPDATE : PLAY;
    }

    static String apk(String repo, long v) {
        String n = name(v);
        return "https://github.com/" + repo + "/releases/download/v" + n + "/" + repo.substring(repo.indexOf('/') + 1) + "-" + n + ".apk";
    }

    /** Uzaktan gelen ad: yalnızca harf, rakam ve verilen işaretler. */
    static boolean plain(String s, String extra) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || extra.indexOf(c) >= 0)) return false;
        }
        return s.length() > 0 && !s.contains("..");
    }

    /** CHANGELOG.md → her sürüm için {numara, tarih, satırlar...}; madde olan satır "• " ile başlar. */
    static String[][] changes(String md) {
        ArrayList<String[]> all = new ArrayList<String[]>();
        ArrayList<String> one = new ArrayList<String>();
        for (String raw : (md + "\n## ").split("\n", -1)) {
            String s = raw.trim();
            if (s.startsWith("## ") || s.equals("##")) {
                if (one.size() > 2) all.add(one.toArray(new String[0]));
                one.clear();
                int a = s.indexOf('['), b = s.indexOf(']');
                if (a < 0 || b < a || version(s.substring(a + 1, b)) < 0) continue;
                one.add(s.substring(a + 1, b));
                one.add(s.length() >= b + 11 ? s.substring(s.length() - 10) : "");
            } else if (one.size() > 0 && s.length() > 0 && !s.startsWith("#")) {
                s = s.replace("**", "").replace("`", "");
                one.add(s.startsWith("- ") ? "• " + s.substring(2) : s);
            }
        }
        return all.toArray(new String[0][]);
    }

    private Rules() {
    }
}
