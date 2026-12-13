package com.mike.stepcounter;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Shared step accounting used by both the activity and the foreground
 * service, so the two never disagree about today's count.
 *
 * TYPE_STEP_COUNTER reports cumulative steps since the phone last rebooted.
 * Today's steps = cumulative - baseline, where the baseline is the
 * cumulative value at the start of today (first sensor event of the day,
 * or just after midnight if the background service is running).
 */
public final class StepStore {
    private static final String PREFS = "step_counter";

    private StepStore() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(Calendar.getInstance().getTime());
    }

    public static String dateKeyDaysAgo(int daysAgo) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    public static String prettyDate(String key) {
        try {
            java.util.Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(key);
            return new SimpleDateFormat("EEE MMM d", Locale.US).format(d);
        } catch (Exception e) {
            return key;
        }
    }

    // ---- settings ----
    public static int goal(Context c) { return prefs(c).getInt("goal", 10000); }
    public static void setGoal(Context c, int goal) {
        prefs(c).edit().putInt("goal", Math.max(100, goal)).apply();
    }
    /** Stride length in centimetres. Default 76 cm (about 30 inches). */
    public static int strideCm(Context c) { return prefs(c).getInt("stride_cm", 76); }
    public static void setStrideCm(Context c, int cm) {
        prefs(c).edit().putInt("stride_cm", Math.max(30, Math.min(150, cm))).apply();
    }

    // ---- state readouts for diagnostics ----
    public static long baseline(Context c) { return prefs(c).getLong("baseline", -1L); }
    public static long lastCumulative(Context c) { return prefs(c).getLong("last_cumulative", -1L); }
    public static String baselineDate(Context c) { return prefs(c).getString("baseline_date", ""); }
    public static long lastEventWallMs(Context c) { return prefs(c).getLong("last_event_wall", 0L); }
    public static int todaySteps(Context c) {
        if (!todayKey().equals(baselineDate(c))) {
            // New day and no sensor event yet today: today is 0 until the
            // first event sets the baseline (background service avoids this).
            return prefs(c).getInt("fallback_steps", 0) > 0
                    && todayKey().equals(prefs(c).getString("fallback_date", ""))
                    ? prefs(c).getInt("fallback_steps", 0) : 0;
        }
        return prefs(c).getInt("today_steps", 0);
    }

    /**
     * Feed a raw TYPE_STEP_COUNTER value. Returns today's step count.
     * Handles first run, midnight rollover (finalizing the previous day
     * into history), and reboot (cumulative value resets toward zero;
     * detected via the value dropping or elapsedRealtime going backwards).
     */
    public static synchronized int onCumulative(Context c, long cumulative) {
        SharedPreferences p = prefs(c);
        String today = todayKey();
        String baseDate = p.getString("baseline_date", "");
        long base = p.getLong("baseline", -1L);
        long lastCum = p.getLong("last_cumulative", -1L);
        int storedToday = p.getInt("today_steps", 0);
        long lastElapsed = p.getLong("last_elapsed", -1L);
        long elapsed = SystemClock.elapsedRealtime();

        SharedPreferences.Editor e = p.edit();
        boolean rebooted = (lastElapsed > 0 && elapsed < lastElapsed)
                || (base >= 0 && cumulative < base)
                || (lastCum >= 0 && cumulative < lastCum && today.equals(baseDate));

        if (!today.equals(baseDate)) {
            // Date changed (or first ever event). Finalize the old day with
            // the last count we recorded for it, then start today fresh.
            if (!baseDate.isEmpty()) {
                putHistory(e, p, baseDate, storedToday);
            }
            base = cumulative;
            storedToday = 0;
            e.putString("baseline_date", today);
        } else if (rebooted) {
            // Cumulative counter reset by a reboot: shift the baseline so
            // today's already-counted steps are preserved.
            base = cumulative - storedToday;
        } else if (base < 0) {
            base = cumulative;
            storedToday = 0;
        }

        int todaySteps = (int) Math.max(0L, cumulative - base);
        e.putLong("baseline", base);
        e.putLong("last_cumulative", cumulative);
        e.putInt("today_steps", todaySteps);
        e.putLong("last_elapsed", elapsed);
        e.putLong("last_event_wall", System.currentTimeMillis());
        putHistory(e, p, today, todaySteps);
        e.apply();
        return todaySteps;
    }

    /** Reset today to zero by moving the baseline to the current cumulative. */
    public static synchronized void resetToday(Context c) {
        SharedPreferences p = prefs(c);
        long lastCum = p.getLong("last_cumulative", -1L);
        SharedPreferences.Editor e = p.edit();
        e.putString("baseline_date", todayKey());
        if (lastCum >= 0) e.putLong("baseline", lastCum);
        e.putInt("today_steps", 0);
        e.putInt("fallback_steps", 0);
        e.putString("fallback_date", todayKey());
        putHistory(e, p, todayKey(), 0);
        e.apply();
    }

    // ---- accelerometer fallback (only used when no step sensor) ----
    public static synchronized int addFallbackStep(Context c) {
        SharedPreferences p = prefs(c);
        String today = todayKey();
        String fbDate = p.getString("fallback_date", "");
        int steps = p.getInt("fallback_steps", 0);
        SharedPreferences.Editor e = p.edit();
        if (!today.equals(fbDate)) {
            if (!fbDate.isEmpty()) putHistory(e, p, fbDate, steps);
            steps = 0;
            e.putString("fallback_date", today);
            e.putString("baseline_date", today);
        }
        steps++;
        e.putInt("fallback_steps", steps);
        e.putInt("today_steps", steps);
        e.putLong("last_event_wall", System.currentTimeMillis());
        putHistory(e, p, today, steps);
        e.apply();
        return steps;
    }

    public static int fallbackSteps(Context c) {
        SharedPreferences p = prefs(c);
        return todayKey().equals(p.getString("fallback_date", ""))
                ? p.getInt("fallback_steps", 0) : 0;
    }

    // ---- history: "yyyy-MM-dd=steps;yyyy-MM-dd=steps" ----
    private static void putHistory(SharedPreferences.Editor e, SharedPreferences p,
                                   String date, int steps) {
        Map<String, Integer> map = parseHistory(p.getString("history", ""));
        map.put(date, steps);
        // Keep the last 60 days only.
        while (map.size() > 60) {
            String oldest = ((TreeMap<String, Integer>) map).firstKey();
            map.remove(oldest);
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> en : map.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(en.getKey()).append('=').append(en.getValue());
        }
        e.putString("history", sb.toString());
    }

    public static Map<String, Integer> history(Context c) {
        return parseHistory(prefs(c).getString("history", ""));
    }

    private static Map<String, Integer> parseHistory(String s) {
        Map<String, Integer> map = new TreeMap<>();
        if (s == null || s.isEmpty()) return map;
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                map.put(part.substring(0, eq),
                        Integer.parseInt(part.substring(eq + 1)));
            } catch (NumberFormatException ignored) {}
        }
        return map;
    }
}
