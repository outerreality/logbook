package com.outerreality.logbookwidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Talks to the logbook (the same Apps Script web app the phone app uses) with the widget's own key, and keeps the last
 * answers on the phone so the widget works with no signal.
 */
public final class Api {
    private Api() {}

    static final String API_URL =
        "https://script.google.com/macros/s/AKfycbz25gyxupquJB7s0GD9FtI3_QNv7g1gwvrG5H8iumHt16u7S_BCc8T066D8hd56WSCU/exec";
    static final String APP_URL = "https://outerreality.github.io/logbook/";

    private static final String PREFS = "widget";
    static final String K_KEY = "key", K_DATA = "data", K_AT = "at", K_FAILED = "failed", K_AUTH = "auth", K_CODES = "codes", K_ERR = "err",
        K_SEL = "sel", K_SEL_AT = "selAt", K_PICKS = "picks";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    static String key(Context c) { return prefs(c).getString(K_KEY, ""); }
    static boolean connected(Context c) { return !key(c).isEmpty() && !prefs(c).getBoolean(K_AUTH, false); }

    /** Thrown when the logbook says the key is wrong (a new widget key was made). */
    static final class AuthException extends Exception { AuthException(String m) { super(m); } }

    /** One request: {w: key, fn, args} -> result. Network: call from a background thread only. */
    static Object call(Context c, String fn, JSONArray args) throws Exception {
        String key = key(c);
        if (key.isEmpty()) throw new AuthException("Not Connected");
        JSONObject body = new JSONObject();
        body.put("w", key);
        body.put("fn", fn);
        body.put("args", args == null ? new JSONArray() : args);
        // Apps Script answers a POST with a redirect to the result, which is fetched with a GET.
        HttpURLConnection h = (HttpURLConnection) new URL(API_URL).openConnection();
        h.setInstanceFollowRedirects(false);
        h.setConnectTimeout(20000);
        h.setReadTimeout(60000);
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "text/plain;charset=utf-8");
        try (OutputStream os = h.getOutputStream()) { os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = h.getResponseCode();
        String text;
        if (code >= 300 && code < 400) {
            String loc = h.getHeaderField("Location");
            h.disconnect();
            if (loc == null) throw new Exception("No Answer");
            HttpURLConnection g = (HttpURLConnection) new URL(loc).openConnection();
            g.setConnectTimeout(20000);
            g.setReadTimeout(60000);
            text = read(g);
        } else {
            text = read(h);
        }
        JSONObject res = new JSONObject(text);
        if (!res.optBoolean("ok")) {
            String err = res.optString("error", "Something Went Wrong");
            if (res.optBoolean("auth")) throw new AuthException(err);
            throw new Exception(err);
        }
        return res.opt("result");
    }

    private static String read(HttpURLConnection h) throws Exception {
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        if (in == null) throw new Exception("No Answer (" + code + ")");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try { while ((n = in.read(buf)) > 0) b.write(buf, 0, n); } finally { in.close(); h.disconnect(); }
        if (code >= 400) throw new Exception("The Logbook Didn\u2019t Answer (" + code + ")");
        return b.toString("UTF-8");
    }

    /** Downloads the summary and keeps it. Returns true when it worked. */
    static boolean refresh(Context c) {
        SharedPreferences p = prefs(c);
        try {
            Object r = call(c, "getWidget", null);
            JSONObject o = r instanceof JSONObject ? (JSONObject) r : new JSONObject();
            if (!o.optBoolean("ok")) throw new Exception(o.optString("message", "The Schedule Isn\u2019t Available"));
            p.edit().putString(K_DATA, o.toString()).putLong(K_AT, System.currentTimeMillis())
                .putBoolean(K_FAILED, false).putBoolean(K_AUTH, false).putString(K_ERR, "").commit();
            AlarmSetter.fromData(c);                              // Dec 23: Trip Start follows the schedule
            return true;
        } catch (AuthException e) {
            p.edit().putBoolean(K_FAILED, true).putBoolean(K_AUTH, !key(c).isEmpty()).putString(K_ERR, e.getMessage()).apply();
            return false;
        } catch (Exception e) {
            p.edit().putBoolean(K_FAILED, true).putString(K_ERR, String.valueOf(e.getMessage())).apply();
            return false;
        }
    }

    /** The kept legs (soonest first). */
    static List<Logic.Leg> legs(Context c) {
        List<Logic.Leg> out = new ArrayList<>();
        try {
            JSONObject o = new JSONObject(prefs(c).getString(K_DATA, "{}"));
            JSONArray a = o.optJSONArray("legs");
            for (int i = 0; a != null && i < a.length(); i++) out.add(leg(a.getJSONObject(i)));
        } catch (Exception e) { /* nothing kept yet */ }
        return out;
    }

    static Logic.Leg leg(JSONObject j) {
        Logic.Leg l = new Logic.Leg();
        l.key = j.optString("key"); l.flt = j.optString("flt"); l.from = j.optString("from"); l.to = j.optString("to");
        l.sched = j.optString("sched"); l.gate = j.optString("gate"); l.term = j.optString("term");
        l.code = j.optString("code"); l.codeTerm = j.optString("codeTerm"); l.codeGates = j.optString("codeGates"); l.alt = j.optString("alt");
        l.dep = j.optLong("dep"); l.showAt = j.optLong("showAt"); l.until = j.optLong("until");
        l.late = j.optInt("late"); l.gchg = j.optBoolean("gchg"); l.out = j.optBoolean("out");
        l.codeRow = j.optBoolean("codeRow", true);
        l.codes = codes(j.optJSONArray("codes"));
        JSONObject r = j.optJSONObject("arr");
        if (r != null && r.optLong("eta") > 0) {
            Logic.Arr a = new Logic.Arr();
            a.eta = r.optLong("eta"); a.in = r.optBoolean("in"); a.gchg = r.optBoolean("gchg"); a.codeRow = r.optBoolean("codeRow", true);
            a.gate = r.optString("gate"); a.term = r.optString("term"); a.code = r.optString("code");
            a.codeTerm = r.optString("codeTerm"); a.codeGates = r.optString("codeGates");
            a.codes = codes(r.optJSONArray("codes"));
            l.arr = a;
        }
        return l;
    }

    private static List<Logic.Code> codes(JSONArray a) {
        List<Logic.Code> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject j = a.optJSONObject(i);
            if (j != null) out.add(new Logic.Code(j.optString("term"), j.optString("gates"), j.optString("code")));
        }
        return out;
    }

    /** What the widget can show now, with the flight swapped to first (a swap lasts 30 minutes). */
    static List<Logic.Item> items(Context c, long now) {
        List<Logic.Item> list = Logic.items(legs(c), now, prefs(c).getLong(K_AT, 0));
        long at = prefs(c).getLong(K_SEL_AT, 0);
        if (now >= at && now - at < 30 * Logic.MIN) {
            String sel = prefs(c).getString(K_SEL, "");
            for (int i = 1; i < list.size(); i++) if (list.get(i).id().equals(sel)) { list.add(0, list.remove(i)); break; }
        }
        return list;
    }

    /** The swap button: the other flight comes up. */
    static void swap(Context c) {
        List<Logic.Item> list = items(c, System.currentTimeMillis());
        if (list.size() < 2) return;
        prefs(c).edit().putString(K_SEL, list.get(1).id()).putLong(K_SEL_AT, System.currentTimeMillis()).commit();
    }

    /** The code picked in the gate panel for this flight, or null. */
    static Logic.Code pick(Context c, Logic.Item it) {
        try {
            JSONObject p = new JSONObject(prefs(c).getString(K_PICKS, "{}")).optJSONObject(it.id());
            return p == null ? null : Logic.picked(it, p.optString("term"), p.optString("gates"), p.optString("gate"));
        } catch (Exception e) { return null; }
    }

    static void savePick(Context c, Logic.Item it, Logic.Code code) {
        try {
            JSONObject all = new JSONObject(prefs(c).getString(K_PICKS, "{}")), keep = new JSONObject();
            for (Logic.Leg l : legs(c)) for (String id : new String[] { l.key + "|A", l.key + "|D" })   // older flights' picks go
                if (all.has(id)) keep.put(id, all.get(id));
            keep.put(it.id(), new JSONObject().put("term", code.term).put("gates", code.gates).put("gate", it.gate()));
            prefs(c).edit().putString(K_PICKS, keep.toString()).commit();
        } catch (Exception e) { /* the widget keeps its own choice */ }
    }

    /** Puts a new code into the kept summary at once (the next download confirms it). */
    static void patchCode(Context c, String ap, String term, String gates, String code) {
        try {
            SharedPreferences p = prefs(c);
            JSONObject o = new JSONObject(p.getString(K_DATA, "{}"));
            JSONArray a = o.optJSONArray("legs");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                if (j.optString("from").equalsIgnoreCase(ap)) patch(j, Logic.normTerm(term), gates, code);
                if (j.optJSONObject("arr") != null && j.optString("to").equalsIgnoreCase(ap)) patch(j.getJSONObject("arr"), Logic.normTerm(term), gates, code);
            }
            p.edit().putString(K_DATA, o.toString()).apply();
        } catch (Exception e) { /* the next download fixes it */ }
    }

    private static void patch(JSONObject j, String term, String gates, String code) throws Exception {
        String t = Logic.normTerm(j.optString("codeTerm")), g = j.optString("codeGates");
        boolean none = j.optString("code").isEmpty() && g.isEmpty() && gates.isEmpty()
            && (term.isEmpty() || term.equals(Logic.normTerm(j.optString("term"))));
        if (none || (!j.optString("code").isEmpty() && t.equals(term) && g.equals(gates))) {
            j.put("code", code);
            j.put("codeRow", true);
            j.put("codeTerm", term);
        }
        JSONArray a = j.optJSONArray("codes");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject r = a.getJSONObject(i);
            if (r.optString("term").equals(term) && r.optString("gates").equals(gates)) r.put("code", code);
        }
    }
}
