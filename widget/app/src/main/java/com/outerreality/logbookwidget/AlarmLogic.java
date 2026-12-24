package com.outerreality.logbookwidget;

import java.util.Iterator;
import java.util.List;

/**
 * The rules for the two alarms (Trip Start and Van Time). No Android parts, so it can be tested alone.
 * Each alarm is one slot that gets rewritten; there is never a second copy. Behind the Van Time slot is a list with every
 * van alarm entered ahead (one per flight); the slot always holds the next one to ring.
 */
public final class AlarmLogic {
    private AlarmLogic() {}

    public static final long MIN = 60000L, HOUR = 60 * MIN;
    /** This close to ringing, Trip Start only moves earlier: a schedule mistake overnight can't make you oversleep. */
    public static final long HOLD = 12 * HOUR;
    /** An alarm the phone couldn't ring on time (off, restarting) still rings if it's at most this late. */
    public static final long LATE = 30 * MIN;
    public static final long SNOOZE = 10 * MIN;
    /** Further ahead than this, the phone isn't shown an upcoming alarm yet (no alarm icon for days). */
    public static final long FAR = 24 * HOUR;

    /** One alarm. at = when it rings (0 = none); snooze = when it rings again (0 = not snoozed). */
    public static final class Slot {
        public String id = "", sub = "", tz = "";   // tz: the hotel's time zone, to show the time in (van only)
        public long at, dep, snooze;
        public int auto;                       // times it snoozed by itself because nobody touched it
        public long miss;                      // van: first download without its flight (0 = it's there)
        public boolean gone;                   // van: its flight is off the schedule; comes back if the flight does
        public boolean off, done;              // switched off by hand; rung and stopped

        public Slot copy() {
            Slot s = new Slot();
            s.id = id; s.sub = sub; s.tz = tz; s.at = at; s.dep = dep; s.snooze = snooze; s.auto = auto; s.off = off; s.done = done; s.miss = miss; s.gone = gone;
            return s;
        }
    }

    /** When it should ring next; 0 = it shouldn't. */
    public static long rings(Slot s) {
        if (s == null || s.at <= 0 || s.off || s.done || s.gone) return 0;
        return s.snooze > 0 ? s.snooze : s.at;
    }

    /** Still to ring, or ringing / snoozed right now. */
    public static boolean pending(Slot s, long now) {
        long r = rings(s);
        return r > 0 && r > now - LATE;
    }

    /**
     * What the logbook says about the next trip out of SFO, put on the kept Trip Start alarm. trip = null: no trip coming up.
     * Returns the slot to keep (a new one when something changed).
     */
    public static Slot trip(Slot cur, Slot trip, long now) {
        if (cur == null) cur = new Slot();
        boolean waiting = cur.at > now && !cur.done, held = waiting && !cur.off && cur.at - now <= HOLD;
        if (trip == null || trip.at <= 0) {
            if (held) return cur;                                      // gone from the schedule at the last minute: still rings
            if (pending(cur, now)) return waiting ? new Slot() : cur;  // (not while it's ringing or snoozed)
            return cur.done && cur.dep > now ? cur : new Slot();
        }
        if (trip.id.equals(cur.id)) {
            Slot n = cur.copy();
            n.sub = trip.sub; n.dep = trip.dep;
            if (cur.done || !waiting) return n;                        // already rung (or ringing): once per trip
            if (held && trip.at > cur.at) return n;                    // later: keeps the earlier time
            n.at = trip.at;
            if (n.at <= now) n.at = trip.dep > now ? now : 0;          // moved so early that it should already have rung: ring now
            return n;
        }
        if (pending(cur, now) && !waiting) return cur;                 // the last one is ringing or snoozed: the new trip waits its turn
        if (held && trip.at > cur.at) return cur;                      // swapped for a later trip at the last minute: the earlier alarm stays
        if (trip.at <= now) return held ? cur : new Slot();
        Slot n = trip.copy();
        n.off = false; n.done = false; n.snooze = 0; n.auto = 0;
        return n;
    }

    /**
     * My own time (or off) for one trip, typed in the logbook app: t.at is already that time. It's my choice, so it may also
     * move later within the last 12 hours, and it rings again if this trip's alarm already had. An earlier trip that still
     * has to ring keeps the slot: returns cur itself, and this trip gets its turn with my time later.
     */
    public static Slot mine(Slot cur, Slot t, boolean off, long now) {
        if (cur != null && !t.id.equals(cur.id) && pending(cur, now) && cur.dep <= t.dep) return cur;
        Slot n = t.copy();
        n.off = off; n.done = false; n.snooze = 0; n.auto = 0;
        return n;
    }

    public static Slot van(long at, String sub) {
        Slot s = new Slot();
        s.id = "van"; s.at = at; s.dep = at; s.sub = sub;
        return s;
    }

    /** A van alarm has to be ahead, and within 90 days (it comes from a link). */
    public static boolean vanOk(long at, long now) { return at > now && at < now + 90 * FAR; }

    /** Is this list entry flight id's alarm? "van" = one set before each flight had its own: known by its flight number and day. */
    static boolean vanIs(Slot s, String id, String flt, long at) {
        if (s.id.equals(id)) return true;
        return s.id.equals("van") && !flt.isEmpty() && s.sub.endsWith(" \u00B7 " + flt) && Math.abs(s.at - at) < 20 * HOUR;
    }

    /** Takes flight id's alarm off the list. True if there was one. */
    public static boolean vanDrop(List<Slot> list, String id, String flt, long at) {
        boolean had = false;
        for (Iterator<Slot> i = list.iterator(); i.hasNext(); ) if (vanIs(i.next(), id, flt, at)) { i.remove(); had = true; }
        return had;
    }

    /** Puts an alarm on the list, in place of the one its flight had. Kept in ringing order. */
    public static void vanPut(List<Slot> list, Slot n, String flt) {
        vanDrop(list, n.id, flt, n.at);
        list.add(n);
        list.sort((x, y) -> Long.compare(x.at, y.at));
    }

    /** Missing on two downloads at least this far apart = really gone. */
    public static final long SURE = 45 * MIN;

    /**
     * After a download: is each van's flight still on the schedule? from / dep: every flight's airport and departure. Any
     * flight out of the van's airport from 12 hours before the alarm to 18 after it counts (a changed flight number or time still
     * needs the van). Within 12 hours of ringing nothing is taken off; alarms from until on (a month with no flights) aren't judged.
     */
    public static void vanGone(List<Slot> list, List<String> from, List<Long> dep, long until, long now) {
        for (Slot s : list) {
            String[] k = s.id.split("\\|");                             // flight | date | from | to
            if (k.length != 4 || k[2].length() != 4) continue;
            boolean there = false;
            for (int i = 0; i < from.size() && !there; i++)
                there = from.get(i).equals(k[2]) && dep.get(i) >= s.at - 12 * HOUR && dep.get(i) <= s.at + 18 * HOUR;
            if (there) { s.miss = 0; s.gone = false; continue; }
            if (s.at - now <= HOLD || s.at >= until) continue;
            if (s.miss == 0) s.miss = now;
            else if (now - s.miss >= SURE) s.gone = true;
        }
    }

    /**
     * What the Van Time slot should hold: the one ringing or snoozed now stays until it's stopped, else the earliest on the
     * list that's on. Takes off the list what has rung, and what's too late to ring (those the phone was off for go in missed).
     */
    public static Slot vanPick(Slot cur, List<Slot> list, long now, List<Slot> missed) {
        if (cur == null) cur = new Slot();
        boolean live = cur.at > 0 && cur.at <= now && pending(cur, now);
        for (Iterator<Slot> i = list.iterator(); i.hasNext(); ) {
            Slot s = i.next();
            boolean same = s.id.equals(cur.id) && s.at == cur.at;
            if (same && live) continue;
            if (same && cur.done && cur.at <= now) { i.remove(); continue; }
            if (s.at < now - LATE) { i.remove(); if (!s.off && !s.gone) missed.add(s); }
        }
        if (live) return cur;
        for (Slot s : list) if (!s.off && !s.gone) return s.copy();                // (sorted: the earliest)
        return new Slot();
    }
}
