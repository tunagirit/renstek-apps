package com.renstek.gamelauncher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** oyunlar.json içindeki bir kayıt. Liste uzaktan geldiği için yabancı adresler atılır. */
final class Game {
    String id, repo, icon;
    /** Oyun değil, uygulama. */
    boolean app;
    /** Eski kuşağı ayıran iç numara (oyunlar.json "enAz"). */
    int floor;
    /** Ekran görüntülerinin adresleri. */
    String[] shots;
    private JSONObject json;

    /** Bozuk kayıtlar atlanır; hiç kayıt kalmazsa null. */
    static Game[] list(String s) {
        if (s == null) return null;
        ArrayList<Game> l = new ArrayList<Game>();
        try {
            JSONObject all = new JSONObject(s);
            // Uygulamalar ayrı dizide: eski launcher yalnızca "oyunlar"ı okur
            for (int k = 0; k < 2; k++) {
                JSONArray a = all.optJSONArray(k == 0 ? "oyunlar" : "uygulamalar");
                for (int i = 0; a != null && i < a.length(); i++) {
                    Game g = a.optJSONObject(i) == null ? null : read(a.getJSONObject(i));
                    if (g == null) continue;
                    g.app = k == 1;
                    l.add(g);
                }
            }
        } catch (JSONException e) {
            return null;
        }
        return l.isEmpty() ? null : l.toArray(new Game[0]);
    }

    private static Game read(JSONObject o) {
        Game g = new Game();
        g.json = o;
        g.id = o.optString("paket");
        g.repo = o.optString("repo");
        if (!g.id.startsWith("com.renstek.") || !Rules.plain(g.id.substring(12), "._")) return null;
        if (!g.repo.startsWith("tunagirit/") || !Rules.plain(g.repo.substring(10), ".-_")) return null;
        if (g.word("ad", false).length() == 0) return null;
        g.icon = o.optString("ikon");
        g.floor = o.optInt("enAz");
        ArrayList<String> l = new ArrayList<String>();
        JSONArray a = o.optJSONArray("gorseller");
        for (int i = 0; a != null && i < a.length(); i++)
            if (Rules.plain(a.optString(i), ".-_/")) l.add("https://raw.githubusercontent.com/" + g.repo + "/main/" + a.optString(i));
        g.shots = l.toArray(new String[0]);
        return g;
    }

    /** Oyun metinleri yalnızca Türkçe ve İngilizce. */
    private String word(String key, boolean tr) {
        JSONObject o = json.optJSONObject(key);
        return o == null ? "" : tr && o.has("tr") ? o.optString("tr") : o.optString("en");
    }

    String name(boolean tr) {
        return word("ad", tr);
    }

    String about(boolean tr) {
        return word("aciklama", tr);
    }

    /** Başlık ve açıklama çiftleri. */
    String[][] features(boolean tr) {
        JSONObject o = json.optJSONObject("ozellikler");
        JSONArray a = o == null ? null : tr && o.has("tr") ? o.optJSONArray("tr") : o.optJSONArray("en");
        String[][] r = new String[a == null ? 0 : a.length()][];
        for (int i = 0; i < r.length; i++) {
            JSONArray f = a.optJSONArray(i);
            r[i] = f == null ? new String[] {"", ""} : new String[] {f.optString(0), f.optString(1)};
        }
        return r;
    }

    private static final Pattern TAG = Pattern.compile("<(rect|circle|text) ([^>]*?)/?>([^<]*)"), ATTR = Pattern.compile("([\\w-]+)=\"([^\"]*)\"");

    /** SVG'nin oyun simgelerine yeten kısmı: rect, circle ve ortalı text; 64 birimlik kare. */
    static Bitmap draw(String svg, int size, Typeface face) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(size / 64f, size / 64f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(face);
        p.setTextAlign(Paint.Align.CENTER);
        RectF r = new RectF();
        Matcher m = TAG.matcher(svg);
        while (m.find()) {
            java.util.HashMap<String, String> a = new java.util.HashMap<String, String>();
            Matcher k = ATTR.matcher(m.group(2));
            while (k.find()) a.put(k.group(1), k.group(2));
            float round = num(a, "rx", 0);
            if (m.group(1).equals("circle")) {
                round = num(a, "r", 0);
                float x = num(a, "cx", 0), y = num(a, "cy", 0);
                r.set(x - round, y - round, x + round, y + round);
            } else r.set(num(a, "x", 0), num(a, "y", 0), num(a, "x", 0) + num(a, "width", 0), num(a, "y", 0) + num(a, "height", 0));
            for (int stroke = 0; stroke < 2; stroke++) {
                int color = color(a.get(stroke == 0 ? "fill" : "stroke"));
                if (color == 0) continue;
                p.setColor(color);
                p.setAlpha((int) (255 * num(a, "opacity", 1)));
                p.setStyle(stroke == 0 ? Paint.Style.FILL : Paint.Style.STROKE);
                p.setStrokeWidth(num(a, "stroke-width", 1));
                if (m.group(1).equals("text")) {
                    p.setTextSize(num(a, "font-size", 10));
                    c.drawText(m.group(3), num(a, "x", 0), num(a, "y", 0), p);
                } else c.drawRoundRect(r, round, round, p);
            }
        }
        return b;
    }

    private static float num(java.util.HashMap<String, String> a, String k, float or) {
        try {
            return a.containsKey(k) ? Float.parseFloat(a.get(k)) : or;
        } catch (NumberFormatException e) {
            return or;
        }
    }

    /** "#F26B1F" ya da "#fff"; yoksa 0. */
    private static int color(String s) {
        if (s == null || !s.startsWith("#")) return 0;
        if (s.length() == 4) s = "#" + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2) + s.charAt(3) + s.charAt(3);
        try {
            return Color.parseColor(s);
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }
}
