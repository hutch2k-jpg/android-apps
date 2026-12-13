package com.mike.subliminalblaster;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Settings + affirmations, persisted in SharedPreferences. */
public class Prefs {
    private static final String NAME = "subliminal_blaster";

    public static final String[] COLOR_NAMES = {
            "Gold", "White", "Cyan", "Pink", "Green", "Orange", "Lavender"
    };
    public static final int[] COLOR_VALUES = {
            Color.parseColor("#FFD54F"), Color.WHITE, Color.parseColor("#4DD0E1"),
            Color.parseColor("#F48FB1"), Color.parseColor("#81C784"),
            Color.parseColor("#FFB74D"), Color.parseColor("#B39DDB")
    };

    public static final String[] POSITION_NAMES = {"Center", "Top", "Bottom", "Random"};
    public static final int POS_CENTER = 0, POS_TOP = 1, POS_BOTTOM = 2, POS_RANDOM = 3;

    public static class Settings {
        public int flashMs = 50;          // 16..500
        public int intervalMs = 2000;     // 500..10000 gap between flashes
        public int textSizeSp = 32;       // 14..72
        public int opacity = 90;          // 10..100
        public int colorIndex = 0;
        public int position = POS_CENTER;
        public boolean pill = true;
        public boolean shuffle = false;
        public int timerMinutes = 20;     // 0 = infinite, else 10..60
        public int mode = 0;              // 0 = over other apps, 1 = fullscreen
        public boolean vibrateOnFinish = true;
    }

    public static class Aff {
        public String text;
        public boolean enabled;
        public Aff(String text, boolean enabled) { this.text = text; this.enabled = enabled; }
    }

    public static String[] defaultTexts() {
        return new String[]{
                "I am calm and confident",
                "I focus easily and deeply",
                "I am worthy of good things",
                "My mind is clear and steady",
                "I handle challenges with ease",
                "I am strong, healthy, and energized",
                "Abundance flows into my life",
                "I trust myself and my choices",
                "Every day I grow a little better",
                "I am relaxed and at peace",
                "I attract positive opportunities",
                "I am grateful for what I have"
        };
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static Settings loadSettings(Context c) {
        SharedPreferences p = sp(c);
        Settings s = new Settings();
        s.flashMs = clamp(p.getInt("flashMs", s.flashMs), 16, 500);
        s.intervalMs = clamp(p.getInt("intervalMs", s.intervalMs), 500, 10000);
        s.textSizeSp = clamp(p.getInt("textSizeSp", s.textSizeSp), 14, 72);
        s.opacity = clamp(p.getInt("opacity", s.opacity), 10, 100);
        s.colorIndex = clamp(p.getInt("colorIndex", s.colorIndex), 0, COLOR_VALUES.length - 1);
        s.position = clamp(p.getInt("position", s.position), 0, 3);
        s.pill = p.getBoolean("pill", s.pill);
        s.shuffle = p.getBoolean("shuffle", s.shuffle);
        s.timerMinutes = p.getInt("timerMinutes", s.timerMinutes);
        s.mode = clamp(p.getInt("mode", s.mode), 0, 1);
        s.vibrateOnFinish = p.getBoolean("vibrateOnFinish", s.vibrateOnFinish);
        return s;
    }

    public static void saveSettings(Context c, Settings s) {
        sp(c).edit()
                .putInt("flashMs", s.flashMs)
                .putInt("intervalMs", s.intervalMs)
                .putInt("textSizeSp", s.textSizeSp)
                .putInt("opacity", s.opacity)
                .putInt("colorIndex", s.colorIndex)
                .putInt("position", s.position)
                .putBoolean("pill", s.pill)
                .putBoolean("shuffle", s.shuffle)
                .putInt("timerMinutes", s.timerMinutes)
                .putInt("mode", s.mode)
                .putBoolean("vibrateOnFinish", s.vibrateOnFinish)
                .apply();
    }

    public static List<Aff> loadAffirmations(Context c) {
        List<Aff> list = new ArrayList<>();
        String json = sp(c).getString("affirmations", null);
        if (json != null) {
            try {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String t = o.optString("t", "").trim();
                    if (!t.isEmpty()) list.add(new Aff(t, o.optBoolean("e", true)));
                }
            } catch (Exception ignored) { }
        }
        if (list.isEmpty()) {
            for (String t : defaultTexts()) list.add(new Aff(t, true));
        }
        return list;
    }

    public static void saveAffirmations(Context c, List<Aff> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Aff a : list) {
                JSONObject o = new JSONObject();
                o.put("t", a.text);
                o.put("e", a.enabled);
                arr.put(o);
            }
            sp(c).edit().putString("affirmations", arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static List<String> enabledTexts(Context c) {
        List<String> out = new ArrayList<>();
        for (Aff a : loadAffirmations(c)) if (a.enabled) out.add(a.text);
        return out;
    }

    public static boolean seenWarning(Context c) { return sp(c).getBoolean("seenWarning", false); }
    public static void setSeenWarning(Context c) { sp(c).edit().putBoolean("seenWarning", true).apply(); }

    public static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
