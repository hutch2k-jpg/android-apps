package com.mike.subliminalblaster;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;
import java.util.Random;

/**
 * Cycles affirmations: show briefly, hide, wait, repeat.
 * Optional countdown timer (timerMinutes 0 = infinite).
 * Text-only flashes — never a full-screen strobe.
 */
public class FlashEngine {
    public interface Listener {
        void show(String text);
        void hide();
        void tick(long remainingMs, int flashes); // remainingMs -1 = infinite
        void finished(int flashes);
    }

    private final Prefs.Settings s;
    private final List<String> texts;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private boolean running = false;
    private boolean paused = false;
    private int index = 0;
    private int lastIndex = -1;
    private int flashes = 0;
    private long endAt = 0;          // elapsedRealtime deadline, 0 = infinite
    private long pausedRemaining = -1;

    private final Runnable flashCycle = new Runnable() {
        @Override public void run() {
            if (!running || paused) return;
            if (texts.isEmpty()) { stop(); return; }
            String text = nextText();
            flashes++;
            listener.show(text);
            handler.postDelayed(hideRunnable, s.flashMs);
            handler.postDelayed(this, (long) s.flashMs + s.intervalMs);
        }
    };
    private final Runnable hideRunnable = new Runnable() {
        @Override public void run() { listener.hide(); }
    };
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!running || paused) return;
            long remaining = remainingMs();
            listener.tick(remaining, flashes);
            if (remaining == 0) { finish(); return; }
            handler.postDelayed(this, 250);
        }
    };

    public FlashEngine(Prefs.Settings settings, List<String> texts, Listener listener) {
        this.s = settings;
        this.texts = texts;
        this.listener = listener;
    }

    private String nextText() {
        if (s.shuffle && texts.size() > 1) {
            int i;
            do { i = random.nextInt(texts.size()); } while (i == lastIndex);
            lastIndex = i;
            return texts.get(i);
        }
        String t = texts.get(index % texts.size());
        index++;
        return t;
    }

    public void start() {
        if (running) return;
        running = true;
        paused = false;
        flashes = 0;
        index = 0;
        lastIndex = -1;
        endAt = s.timerMinutes > 0
                ? SystemClock.elapsedRealtime() + s.timerMinutes * 60_000L : 0;
        listener.tick(remainingMs(), flashes);
        handler.post(flashCycle);
        handler.post(ticker);
    }

    public void pause() {
        if (!running || paused) return;
        paused = true;
        pausedRemaining = remainingMs();
        handler.removeCallbacks(flashCycle);
        handler.removeCallbacks(hideRunnable);
        handler.removeCallbacks(ticker);
        listener.hide();
        listener.tick(pausedRemaining, flashes);
    }

    public void resume() {
        if (!running || !paused) return;
        paused = false;
        if (pausedRemaining >= 0) {
            endAt = SystemClock.elapsedRealtime() + pausedRemaining;
        }
        handler.postDelayed(flashCycle, 300);
        handler.post(ticker);
    }

    public void stop() {
        running = false;
        paused = false;
        handler.removeCallbacks(flashCycle);
        handler.removeCallbacks(hideRunnable);
        handler.removeCallbacks(ticker);
        listener.hide();
    }

    private void finish() {
        int total = flashes;
        stop();
        listener.finished(total);
    }

    public long remainingMs() {
        if (paused) return pausedRemaining;
        if (endAt == 0) return -1;
        return Math.max(0, endAt - SystemClock.elapsedRealtime());
    }

    public boolean isRunning() { return running; }
    public boolean isPaused() { return paused; }
    public int getFlashes() { return flashes; }

    public static String formatRemaining(long remainingMs) {
        if (remainingMs < 0) return "∞";
        long sec = (remainingMs + 999) / 1000;
        return String.format("%d:%02d", sec / 60, sec % 60);
    }
}
