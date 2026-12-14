package com.mike.pushtotalk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Who else is in the party, from presence heartbeats. Pure Java (no
 * Android dependencies) so expiry/last-seen logic is unit-testable.
 *
 * Members heartbeat every ~5 s and expire after ~20 s of silence, so
 * a departed member disappears promptly but a single lost heartbeat
 * (QoS 0) never makes someone flicker out.
 */
public final class PresenceStore {

    public static final long EXPIRY_MS = 20000;

    public static final class Member {
        public final String id;
        public final String name;
        public final long lastSeenMs;

        Member(String id, String name, long lastSeenMs) {
            this.id = id;
            this.name = name;
            this.lastSeenMs = lastSeenMs;
        }

        public long seenSecondsAgo(long nowMs) {
            return Math.max(0, (nowMs - lastSeenMs) / 1000);
        }
    }

    private final Map<String, Member> members = new HashMap<>();

    /** Record/refresh a member. Returns true if newly appeared. */
    public synchronized boolean seen(String id, String name, long nowMs) {
        if (id == null || id.isEmpty()) return false;
        boolean isNew = !members.containsKey(id);
        String clean = (name == null || name.trim().isEmpty()) ? id : name.trim();
        members.put(id, new Member(id, clean, nowMs));
        return isNew;
    }

    public synchronized boolean remove(String id) {
        return id != null && members.remove(id) != null;
    }

    public synchronized void clear() {
        members.clear();
    }

    /** Drop members silent for longer than EXPIRY_MS. Returns count dropped. */
    public synchronized int prune(long nowMs) {
        int dropped = 0;
        Iterator<Map.Entry<String, Member>> it = members.entrySet().iterator();
        while (it.hasNext()) {
            if (nowMs - it.next().getValue().lastSeenMs > EXPIRY_MS) {
                it.remove();
                dropped++;
            }
        }
        return dropped;
    }

    /** Live members (pruned), sorted by name then id so two people
     *  with the same display name both show, stably ordered. */
    public synchronized List<Member> liveMembers(long nowMs) {
        prune(nowMs);
        List<Member> list = new ArrayList<>(members.values());
        Collections.sort(list, new Comparator<Member>() {
            @Override public int compare(Member a, Member b) {
                int byName = a.name.compareToIgnoreCase(b.name);
                return byName != 0 ? byName : a.id.compareTo(b.id);
            }
        });
        return list;
    }

    /** Number of other live members (excluding self, who is never stored). */
    public synchronized int otherCount(long nowMs) {
        prune(nowMs);
        return members.size();
    }
}
