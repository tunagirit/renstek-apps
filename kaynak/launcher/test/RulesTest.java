package com.renstek.gamelauncher;

public class RulesTest {
    static void is(Object a, Object b) {
        if (!a.equals(b)) throw new AssertionError(a + " != " + b);
    }

    static int st(String v, int code, int floor, String latest) {
        return Rules.state(v, code, true, floor, Rules.version(latest));
    }

    public static void main(String[] x) {
        String[] bad = {"", "v", "0.1", "0.1.1.1", "v0.2.0-beta", "0..1", "+1.0.0", "99999999999.0.0"};
        for (String s : bad) is(Rules.version(s), Rules.NONE);
        is(Rules.name(Rules.version("v0.1.10")), "0.1.10");
        is(st("0.1.9", 1, 0, "v0.1.10"), Rules.UPDATE);
        is(st("0.1.99", 1, 0, "0.2.0"), Rules.UPDATE);
        is(st("0.1.1", 1, 0, "0.1.1"), Rules.PLAY);
        is(st("0.2.0", 1, 0, "0.1.1"), Rules.PLAY);
        // Baştan yazılan Sudoku: adı küçük, iç numarası büyük
        is(st("0.2.2", 2002, 1000000, "0.1.0"), Rules.UPDATE);
        is(st("0.1.0", 6001000, 1000000, "0.1.0"), Rules.PLAY);
        is(st("0.1.0", 6001000, 1000000, "0.1.1"), Rules.UPDATE);
        is(Rules.state("0.2.2", 2002, true, 1000000, Rules.FAILED), Rules.PLAY);
        is(Rules.state("0.1.0", 1, false, 0, Rules.version("0.2.0")), Rules.FOREIGN);
        is(Rules.state(null, 0, false, 0, Rules.ASKING), Rules.WAIT);
        is(Rules.state(null, 0, false, 0, Rules.FAILED), Rules.OFFLINE);
        is(Rules.state(null, 0, false, 0, Rules.NONE), Rules.SOON);
        is(Rules.state(null, 0, false, 0, Rules.version("0.1.0")), Rules.INSTALL);
        is(Rules.apk("tunagirit/renstek-sudoku", Rules.version("0.1.0")), "https://github.com/tunagirit/renstek-sudoku/releases/download/v0.1.0/renstek-sudoku-0.1.0.apk");
        is(Rules.plain("renstek-a", ".-_"), true);
        is(Rules.plain("../b", ".-_/"), false);
        is(Rules.plain("a b", ".-_"), false);
        is(Rules.plain("", ".-_"), false);
        System.out.println("kurallar temiz");
    }
}
