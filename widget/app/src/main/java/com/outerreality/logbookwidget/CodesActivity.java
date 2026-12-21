package com.outerreality.logbookwidget;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Gate Codes: every airport's code (the logbook's Gate Codes tab). Tapping the code on the widget opens this with that
 * airport (and terminal) ready to change.
 */
public class CodesActivity extends Activity {
    static final String EXTRA_AP = "ap", EXTRA_TERM = "term", EXTRA_GATES = "gates", EXTRA_FA_TERM = "faTerm", EXTRA_GATE = "gate";

    static final class Row { String city = "", ap = "", term = "", gates = "", code = ""; }

    private final List<Row> rows = new ArrayList<>(), shown = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout panel;
    private TextView panelTitle, panelHint, loading;
    private EditText apField, termField, gatesField, codeField, search;
    private Button save, addBtn;
    private String oldTerm = null, oldGates = null;   // the row being changed (null = adding a new one)
    private Adapter adapter;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);
        int p = Ui.dp(this, 16);
        root.setPadding(p, p, p, 0);

        LinearLayout head = Ui.row(this);
        head.addView(Ui.text(this, "Gate Codes", 24, Ui.TEXT, true), Ui.weight());
        addBtn = Ui.button(this, "Add", false);
        addBtn.setOnClickListener(v -> openPanel(null, null, null, true));
        head.addView(addBtn, Ui.wrap());
        root.addView(head, Ui.fill());

        // the edit panel: hidden until an airport is picked
        panel = Ui.column(this);
        panel.setBackground(Ui.box(this, Ui.SURFACE, Ui.LINE, 12));
        panel.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 14));
        panelTitle = Ui.text(this, "", 22, Ui.TEXT, true);
        panel.addView(panelTitle);
        panelHint = Ui.text(this, "", 13.5f, Ui.MUTED, false);
        panel.addView(panelHint);
        apField = Ui.field(this, "Airport (ICAO)", false);
        apField.setVisibility(View.GONE);
        LinearLayout.LayoutParams apLp = Ui.fill();
        apLp.topMargin = Ui.dp(this, 8);
        panel.addView(apField, apLp);
        panel.addView(Ui.label(this, "Terminal"));
        termField = Ui.field(this, "All Terminals", false);
        panel.addView(termField, Ui.fill());
        panel.addView(Ui.label(this, "Gates"));
        gatesField = Ui.field(this, "All Gates", false);
        panel.addView(gatesField, Ui.fill());
        panel.addView(Ui.label(this, "Code"));
        codeField = Ui.field(this, "Code", true);
        codeField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        codeField.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE) { doSave(); return true; } return false; });
        panel.addView(codeField, Ui.fill());
        LinearLayout btns = Ui.row(this);
        Button cancel = Ui.button(this, "Cancel", false);
        cancel.setOnClickListener(v -> closePanel());
        save = Ui.button(this, "Save", true);
        save.setOnClickListener(v -> doSave());
        LinearLayout.LayoutParams l1 = Ui.weight(), l2 = Ui.weight();
        l2.leftMargin = Ui.dp(this, 10);
        btns.addView(cancel, l1);
        btns.addView(save, l2);
        LinearLayout.LayoutParams bl = Ui.fill();
        bl.topMargin = Ui.dp(this, 14);
        panel.addView(btns, bl);
        panel.setVisibility(View.GONE);
        LinearLayout.LayoutParams pl = Ui.fill();
        pl.topMargin = Ui.dp(this, 12);
        root.addView(panel, pl);

        search = Ui.field(this, "Search Airports", false);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable e) { filter(); }
        });
        LinearLayout.LayoutParams sl = Ui.fill();
        sl.topMargin = Ui.dp(this, 12);
        root.addView(search, sl);

        loading = Ui.text(this, "Loading\u2026", 14, Ui.MUTED, false);
        loading.setPadding(0, Ui.dp(this, 12), 0, 0);
        root.addView(loading);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, pos, id) -> {
            Row r = shown.get(pos);
            openPanel(r.ap, r.term, r.gates, false);
        });
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        ll.topMargin = Ui.dp(this, 6);
        root.addView(list, ll);
        setContentView(root);

        readKept();
        fromIntent(getIntent());
        load();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        fromIntent(i);
    }

    private void fromIntent(Intent i) {
        String ap = i == null ? null : i.getStringExtra(EXTRA_AP);
        if (ap == null || ap.isEmpty()) return;
        openPanel(ap, i.getStringExtra(EXTRA_TERM), i.getStringExtra(EXTRA_GATES), false);
        String fa = i.getStringExtra(EXTRA_FA_TERM), gate = i.getStringExtra(EXTRA_GATE);
        String hint = (gate != null && !gate.isEmpty() ? "Your Gate: " + gate : "")
            + (fa != null && !fa.isEmpty() ? (gate != null && !gate.isEmpty() ? " \u00B7 " : "") + "Terminal " + fa : "");
        if (!hint.isEmpty()) { panelHint.setText(hint); panelHint.setVisibility(View.VISIBLE); }
    }

    // ---------- the edit panel ----------
    private void openPanel(String ap, String term, String gates, boolean adding) {
        panel.setVisibility(View.VISIBLE);
        panelHint.setText("");
        panelHint.setVisibility(View.GONE);
        apField.setVisibility(adding ? View.VISIBLE : View.GONE);
        apField.setText(adding ? "" : ap);
        Row r = adding ? null : find(ap, term, gates);
        panelTitle.setText(adding ? "New Code" : ap);
        if (!adding) { Row any = r != null ? r : first(ap); if (any != null && !any.city.isEmpty()) panelTitle.setText(ap + " \u00B7 " + any.city); }
        termField.setText(term == null ? "" : term);
        gatesField.setText(gates == null ? "" : gates);
        oldTerm = adding ? null : (term == null ? "" : term);
        oldGates = adding ? null : (gates == null ? "" : gates);
        codeField.setText(r == null ? "" : r.code);
        EditText first = adding ? apField : codeField;
        first.requestFocus();
        first.setSelection(first.getText().length());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        first.post(() -> {
            InputMethodManager im = getSystemService(InputMethodManager.class);
            if (im != null) im.showSoftInput(first, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void closePanel() {
        panel.setVisibility(View.GONE);
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(codeField.getWindowToken(), 0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void doSave() {
        if (busy) return;
        final String ap = (apField.getVisibility() == View.VISIBLE ? apField.getText().toString() : panelTitle.getText().toString().split(" ")[0])
            .trim().toUpperCase(Locale.US);
        final String gates = gatesField.getText().toString().trim().toUpperCase(Locale.US);
        final String term = termField.getText().toString().trim().toUpperCase(Locale.US);
        final String code = codeField.getText().toString().trim();
        if (!ap.matches("[A-Z0-9]{3,4}")) { Toast.makeText(this, "Type The Airport\u2019s ICAO Code", Toast.LENGTH_SHORT).show(); return; }
        final String old = oldTerm == null ? term : oldTerm, oldG = oldGates == null ? gates : oldGates;
        busy = true;
        save.setEnabled(false);
        save.setText("Saving\u2026");
        new Thread(() -> {
            String err = null;
            try {
                JSONObject req = new JSONObject();
                req.put("ap", ap); req.put("term", term); req.put("gates", gates); req.put("code", code);
                req.put("oldTerm", old); req.put("oldGates", oldG);
                Object res = Api.call(this, "setGateCode", new JSONArray().put(req));
                keep(res);
                Api.patchCode(this, ap, term, normGates(gates), code);
                FlightWidget.update(this);                 // the widget shows the new code at once
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String fe = err;
            ui.post(() -> {
                busy = false;
                save.setEnabled(true);
                save.setText("Save");
                if (fe != null) { Toast.makeText(this, fe, Toast.LENGTH_LONG).show(); return; }
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
                closePanel();
                readKept();
            });
            if (fe == null) { Api.refresh(this); FlightWidget.update(this); }
        }).start();
    }

    // ---------- the list ----------
    private void load() {
        new Thread(() -> {
            String err = null;
            try { keep(Api.call(this, "getGateCodes", null)); } catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            ui.post(() -> {
                readKept();
                if (fe != null && rows.isEmpty()) loading.setText(fe);
            });
        }).start();
    }

    private void keep(Object res) throws Exception {
        if (!(res instanceof JSONObject)) return;
        JSONArray a = ((JSONObject) res).optJSONArray("rows");
        if (a != null) Api.prefs(this).edit().putString(Api.K_CODES, a.toString()).apply();
    }

    private void readKept() {
        rows.clear();
        try {
            JSONArray a = new JSONArray(Api.prefs(this).getString(Api.K_CODES, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Row r = new Row();
                r.city = j.optString("city"); r.ap = j.optString("ap"); r.term = j.optString("term");
                r.gates = j.optString("gates"); r.code = j.optString("code");
                rows.add(r);
            }
        } catch (Exception e) { /* nothing kept yet */ }
        loading.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        if (panel.getVisibility() == View.VISIBLE && apField.getVisibility() == View.GONE && codeField.getText().length() == 0) {
            Row r = find(panelTitle.getText().toString().split(" ")[0], oldTerm, oldGates);
            if (r != null && !r.code.isEmpty()) codeField.setText(r.code);
        }
        filter();
    }

    private Row find(String ap, String term, String gates) {
        String t = Logic.normTerm(term), g = normGates(gates);
        for (Row r : rows) if (r.ap.equalsIgnoreCase(ap) && Logic.normTerm(r.term).equals(t) && normGates(r.gates).equals(g)) return r;
        return null;
    }

    private Row first(String ap) {
        for (Row r : rows) if (r.ap.equalsIgnoreCase(ap)) return r;
        return null;
    }

    /** "a1 \u2013 a14,b" -> "A1-A14, B" (the same tidy form the logbook keeps). */
    static String normGates(String s) {
        if (s == null) return "";
        String t = s.trim().toUpperCase(Locale.US).replaceAll("[\u2013\u2014]", "-").replaceAll("\\s*-\\s*", "-").replaceFirst("^GATES?\\s*", "");
        StringBuilder b = new StringBuilder();
        for (String p : t.split("[,;\\s]+")) { if (p.isEmpty()) continue; if (b.length() > 0) b.append(", "); b.append(p); }
        return b.toString();
    }

    private void filter() {
        String q = search.getText().toString().trim().toUpperCase(Locale.US);
        shown.clear();
        for (Row r : rows) if (q.isEmpty() || r.ap.contains(q) || r.city.toUpperCase(Locale.US).contains(q)) shown.add(r);
        adapter.notifyDataSetChanged();
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View v, ViewGroup parent) {
            Row r = shown.get(i);
            CodesActivity a = CodesActivity.this;
            LinearLayout row = Ui.row(a);
            row.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
            LinearLayout left = Ui.column(a);
            left.addView(Ui.text(a, r.city.isEmpty() ? r.ap : r.city, 17, Ui.TEXT, true));
            StringBuilder d = new StringBuilder(r.city.isEmpty() ? "" : r.ap);
            if (!r.term.isEmpty()) d.append(d.length() > 0 ? " \u00B7 " : "").append("Terminal ").append(r.term);
            if (!r.gates.isEmpty()) d.append(d.length() > 0 ? " \u00B7 " : "").append("Gates ").append(r.gates);
            if (d.length() > 0) left.addView(Ui.text(a, d.toString(), 13.5f, Ui.MUTED, false));
            row.addView(left, Ui.weight());
            TextView code = Ui.text(a, r.code.isEmpty() ? "Add" : r.code, 17, r.code.isEmpty() ? Ui.MUTED : Ui.TEXT, !r.code.isEmpty());
            code.setGravity(Gravity.END);
            code.setPadding(Ui.dp(a, 10), 0, 0, 0);
            row.addView(code, Ui.wrap());
            return row;
        }
    }
}
