package com.renstek.gamelauncher;

import android.content.SharedPreferences;
import java.util.Locale;

/** Legacy paketinde başka olan iki çağrı; oradaki karşılığı legacy/src içindedir. */
final class Modern {
    static void save(SharedPreferences.Editor e) {
        e.apply();
    }

    static Locale locale(String tag) {
        return Locale.forLanguageTag(tag);
    }

    private Modern() {
    }
}
