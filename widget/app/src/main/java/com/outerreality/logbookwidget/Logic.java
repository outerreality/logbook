package com.outerreality.logbookwidget;

import java.util.ArrayList;
import java.util.List;

/**
 * What the widget shows and when, worked out from the logbook's summary. No Android parts, so it can be tested alone.
 *
 * A leg shows from showAt (4 hours before departure) until it blocks out: FlightAware's actual out time (out), or, without
 * one, the expected out time (until: the new estimate when it's delayed). The next leg comes up as soon as the one before
 * it is gone, if it's within its own 4 hours.
 *
 * A leg also shows around its arrival (arr: 1 hour before to 1 hour after the estimated arrival) with the arrival
 * airport's gate and code. The logbook leaves arr out for the maintenance bases. When an arrival and the next departure
 * are both due, the widget has a button that swaps between them.
 */
public final class Logic {
    private Logic() {}

    public static final long MIN = 60000L;

    /** One leg from the logbook's summary. */
    public static final class Leg {
        public String key = "", flt = "", from = "", to = "", sched = "", gate = "", term = "", code = "", codeTerm = "", codeGates = "", alt = "";
        public long dep, showAt, until;
        public int late;
        public boolean gchg, out, codeRow = true;
        public List<Code> codes = new ArrayList<>();      // every code at the airport, only when there's more than one
        public Arr arr;                                   // the arrival view, or null
    }

    /** The arrival view's facts. */
    public static final class Arr {
        public long eta;
        public boolean in, gchg, codeRow = true;
        public String gate = "", term = "", code = "", codeTerm = "", codeGates = "";
        public List<Code> codes = new ArrayList<>();
    }

    /** One of an airport's gate codes. */
    public static final class Code {
        public String term = "", gates = "", code = "";
        public Code() {}
        public Code(String term, String gates, String code) { this.term = term; this.gates = gates; this.code = code; }
    }

    /** One thing the widget can show: a leg's departure or its arrival. */
    public static final class Item {
        public final Leg leg;
        public final boolean arr;
        public Item(Leg leg, boolean arr) { this.leg = leg; this.arr = arr; }
        public String id() { return leg.key + (arr ? "|A" : "|D"); }
        public String airport() { return arr ? leg.to : leg.from; }
        public String gate() { return arr ? leg.arr.gate : leg.gate; }
        public String term() { return arr ? leg.arr.term : leg.term; }
        public boolean gchg() { return arr ? leg.arr.gchg : leg.gchg; }
        public boolean codeRow() { return arr ? leg.arr.codeRow : leg.codeRow; }
        public List<Code> codes() { return arr ? leg.arr.codes : leg.codes; }
        /** The code the logbook picked for the gate. */
        public Code auto() { return arr ? new Code(leg.arr.codeTerm, leg.arr.codeGates, leg.arr.code) : new Code(leg.codeTerm, leg.codeGates, leg.code); }
    }

    static final long HOUR = 60 * MIN;
    static final long SWITCH = 30 * MIN;                  // the arrival comes first until this long after block in
    static final long OFFLINE_EXTRA = 2 * HOUR;           // no news since before it was due in: keep the arrival up longer

    static boolean gone(Leg l, long now) { return l.out || l.until <= now; }

    static long arrStart(Leg l) { return l.arr.eta - HOUR; }

    /** When a leg's arrival leaves the widget. at = the last good download: with none since before the estimated arrival (the
     *  phone was in airplane mode and the flight may be late), it stays up to 3 hours after. */
    static long arrEnd(Leg l, long at) { return l.arr.eta + HOUR + (!l.arr.in && at < l.arr.eta ? OFFLINE_EXTRA : 0); }

    /** The arrival due on the widget now, or null: the last leg that has left, inside its window. */
    static Leg arriving(List<Leg> legs, long now, long at) {
        Leg last = null;
        if (legs != null) for (Leg l : legs) if (l != null && gone(l, now) && (last == null || l.dep > last.dep)) last = l;
        return last != null && last.arr != null && now >= arrStart(last) && now < arrEnd(last, at) ? last : null;
    }

    /** What the widget can show now, the one it opens on first. Empty = blank. */
    public static List<Item> items(List<Leg> legs, long now, long at) {
        List<Item> out = new ArrayList<>();
        Leg a = arriving(legs, now, at), d = showing(legs, now);
        if (a != null) out.add(new Item(a, true));
        if (d != null) {
            boolean settled = a != null && now >= a.arr.eta + SWITCH && (a.arr.in || at >= a.arr.eta);
            out.add(settled ? 0 : out.size(), new Item(d, false));
        }
        return out;
    }

    /** The code a picked row holds now (the pick lasts for that flight unless the gate changes afterward), else the logbook's own. */
    public static Code picked(Item it, String term, String gates, String gateThen) {
        if (term != null && gates != null && it.gate().equals(gateThen == null ? "" : gateThen))
            for (Code c : it.codes()) if (c.term.equals(term) && c.gates.equals(gates)) return c;
        return null;
    }

    /** What the gate box says: your gate, or, after picking another code, the gates that code is for. */
    public static String gateLabel(Item it, Code pick) {
        if (pick == null || same(pick, it.auto())) return it.gate().isEmpty() && it.codes().size() > 1 ? "Gate" : it.gate();
        if (!pick.gates.isEmpty()) return pick.gates;
        return pick.term.isEmpty() ? "Other" : "T" + pick.term;
    }

    /** "1/2": where this one sits in time order (the arrival, then the next departure). */
    public static String place(List<Item> all, Item it) { return (it.arr || all.size() < 2 ? 1 : 2) + "/" + all.size(); }

    public static boolean same(Code a, Code b) { return a != null && b != null && a.term.equals(b.term) && a.gates.equals(b.gates); }

    /** A row's name in the gate panel. */
    public static String rowLabel(Code c, List<Code> all) {
        String t = c.term.isEmpty() ? "" : "Terminal " + c.term;
        if (!c.gates.isEmpty()) return t.isEmpty() ? (c.gates.matches("[A-Z]+") ? c.gates + " Gates" : c.gates) : t + " \u00B7 " + c.gates;
        return !t.isEmpty() ? t : all.size() > 1 ? "All Other Gates" : "All Gates";
    }

    /** The leg that's next (not blocked out, not past its out time), or null. It may not be showing yet. */
    public static Leg next(List<Leg> legs, long now) {
        if (legs == null) return null;
        Leg best = null;
        for (Leg l : legs) {
            if (l == null || l.out || l.until <= now) continue;
            if (best == null || l.until < best.until) best = l;
        }
        return best;
    }

    /** The leg the widget shows right now, or null (the widget is blank). */
    public static Leg showing(List<Leg> legs, long now) {
        Leg n = next(legs, now);
        return n != null && now >= n.showAt ? n : null;
    }

    /** "In 3h 12m", "In 42m" (rounded up, like the app). */
    public static String countdown(Leg l, long now) {
        long min = (l.until - now + MIN - 1) / MIN;
        if (min < 1) min = 1;
        long h = min / 60, m = min % 60;
        return "In " + (h > 0 ? h + "h " + m + "m" : m + "m");
    }

    /** The arrival's status: "In 42m" to the estimated arrival, "Arrived" once FlightAware has it at the gate. */
    public static String arrStatus(Leg l, long now) {
        if (l.arr.in) return "Arrived";
        if (now >= l.arr.eta) return "Arriving";
        Leg t = new Leg();
        t.until = l.arr.eta;
        return countdown(t, now);
    }

    /** The departure time shown: the scheduled local time, moved by the delay ("11:55" + 45 = "12:40"). */
    public static String shownTime(Leg l) {
        if (l.sched == null || !l.sched.matches("\\d\\d:\\d\\d")) return "";
        int t = Integer.parseInt(l.sched.substring(0, 2)) * 60 + Integer.parseInt(l.sched.substring(3)) + Math.max(0, l.late);
        t = ((t % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.US, "%02d:%02d", t / 60, t % 60);
    }

    /** When the widget next needs redrawing: the countdown's next change, the leg leaving, or the next leg appearing. 0 = never. */
    public static long nextRedraw(List<Leg> legs, long now, long at) {
        long t = depRedraw(legs, now);
        if (legs != null) for (Leg l : legs) {
            if (l == null || l.arr == null) continue;
            long[] marks = { Math.max(arrStart(l), l.out ? 0 : l.until), l.arr.eta, l.arr.eta + SWITCH, arrEnd(l, at) };
            for (long m : marks) if (m > now && (t == 0 || m < t)) t = m;
        }
        Leg a = arriving(legs, now, at);
        if (a != null && !a.arr.in && a.arr.eta > now) {              // its countdown
            long step = (a.arr.eta - now) % MIN, m = now + (step == 0 ? MIN : step);
            if (t == 0 || m < t) t = m;
        }
        return t;
    }

    private static long depRedraw(List<Leg> legs, long now) {
        Leg s = showing(legs, now);
        if (s != null) {
            long left = s.until - now;
            long step = left % MIN;
            if (step == 0) step = MIN;
            return Math.min(now + step, s.until);
        }
        Leg n = next(legs, now);
        return n != null ? n.showAt : 0;
    }

    /** How long until the next download of the summary (ms). */
    public static long nextFetchDelay(List<Leg> legs, long now, long at, boolean lastFailed) {
        if (lastFailed) return arriving(legs, now, at) != null ? 5 * MIN : 15 * MIN;
        if (arriving(legs, now, at) != null) return 10 * MIN;
        long d = depFetchDelay(legs, now);
        if (legs != null) for (Leg l : legs)
            if (l != null && l.arr != null && arrStart(l) > now) d = Math.max(MIN, Math.min(d, arrStart(l) - now));
        return d;
    }

    private static long depFetchDelay(List<Leg> legs, long now) {
        Leg n = next(legs, now);
        if (n == null) return 60 * MIN;
        if (now >= n.showAt - 20 * MIN) return 10 * MIN;            // showing (or about to): every 10 minutes
        return Math.max(MIN, Math.min(60 * MIN, n.showAt - now));     // else hourly, and right when it's due to show
    }

    public static String normTerm(String t) {
        if (t == null) return "";
        return t.toUpperCase(java.util.Locale.US).replaceFirst("^TERM(?:INAL)?\\.?\\s*", "").replaceFirst("^T(?=\\d)", "").trim();
    }
}
