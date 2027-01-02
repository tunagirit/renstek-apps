package com.renstek.gamelauncher;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.Locale;

/** Android 1.1'den sonra eklenenler; asıl paketteki karşılığı launcher/src içindedir. */
final class Modern {
    static final int SDK = Integer.parseInt(Build.VERSION.SDK);

    static void save(SharedPreferences.Editor e) {
        if (SDK >= 9) e.apply();
        else e.commit();
    }

    static Locale locale(String tag) {
        if (SDK >= 21) return Locale.forLanguageTag(tag);
        String[] p = tag.split("-");
        if (p.length == 1) return new Locale(p[0]);
        return new Locale(p[0], p[1].equals("Hans") ? "CN" : p[1].equals("Hant") ? "TW" : p[1]);
    }

    /** 3 */
    static Intent launch(PackageManager pm, String p) {
        return pm.getLaunchIntentForPackage(p);
    }

    private Modern() {
    }
}
