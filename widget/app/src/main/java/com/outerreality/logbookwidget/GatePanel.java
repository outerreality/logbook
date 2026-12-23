package com.outerreality.logbookwidget;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * The gate codes panel: tapping the widget's gate box opens it right under the box, over the Home Screen. Every code at
 * that airport, the one in use checked. Tapping one puts it on the widget (kept for that flight unless the gate changes
 * afterward); tapping anywhere else closes it. Works with no signal: the codes come from the kept summary.
 */
public class GatePanel extends Activity {
    static final String EXTRA_ID = "id";
    static final int BLUE = 0xFF7FB2FF, PANEL = 0xFF1C2029, EDGE = 0xFF363E4B, RULE = 0xFF2A303B, SCRIM = 0x8C000000;

    private Rect box;                 // the gate box on the screen (from the Home Screen), or null
    private Dim root;
    private View panel;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
        String id = getIntent().getStringExtra(EXTRA_ID);
        Logic.Item found = null;
        for (Logic.Item x : Api.items(this, System.currentTimeMillis())) if (x.id().equals(id)) found = x;
        if (found == null || found.codes().size() < 2) { FlightWidget.update(this); finish(); return; }
        final Logic.Item it = found;
        box = getIntent().getSourceBounds();
        if (box != null && box.isEmpty()) box = null;
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setBackgroundDrawable(new ColorDrawable(0));             // fully see-through: the Home Screen stays in view

        root = new Dim(this);
        root.setOnClickListener(v -> close());
        Logic.Code pick = Api.pick(this, it), now = pick != null ? pick : it.auto();
        panel = build(it, now);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width(it.codes()), FrameLayout.LayoutParams.WRAP_CONTENT);
        root.addView(panel, lp);
        panel.setAlpha(0f);
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> place());
        setContentView(root);
        panel.animate().alpha(1f).setDuration(120).start();
    }

    /** Under the gate box; above it when there's no room below; in the middle when the box's place isn't known. */
    private void place() {
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        WindowInsets in = root.getRootWindowInsets();
        int top = 0, bottom = 0;
        if (in != null) {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = i.top; bottom = i.bottom;
        }
        int m = Ui.dp(this, 12), gap = Ui.dp(this, 9), w = panel.getWidth(), h = panel.getHeight();
        int minY = top + m, maxY = root.getHeight() - bottom - m - h;
        int x = (root.getWidth() - w) / 2, y = (root.getHeight() - h) / 2;
        if (box != null) {
            Rect r = new Rect(box);
            r.offset(-at[0], -at[1]);
            root.lit = r;
            x = r.left;
            y = r.bottom + gap;
            if (y > maxY && r.top - gap - h >= minY) y = r.top - gap - h;
            root.invalidate();
        }
        panel.setX(Math.max(m, Math.min(x, root.getWidth() - m - w)));
        panel.setY(Math.max(minY, Math.min(y, maxY)));
    }

    /** Wider when a code is long ("Hold 2 And 4, Then 351"). */
    private int width(List<Logic.Code> codes) {
        int longest = 0;
        for (Logic.Code c : codes) longest = Math.max(longest, c.code.length());
        int max = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 40);
        return Math.min(max, Ui.dp(this, longest > 8 ? 340 : 256));
    }

    private View build(Logic.Item it, Logic.Code now) {
        LinearLayout col = Ui.column(this);
        TextView head = Ui.text(this, it.airport() + " Gate Codes", 12.5f, Ui.MUTED, true);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 16), Ui.dp(this, 8));
        col.addView(head);
        LinearLayout list = Ui.column(this);
        for (Logic.Code c : it.codes()) list.addView(row(it, c, Logic.same(c, now)), Ui.fill());
        ScrollView sv = new ScrollView(this) {
            @Override protected void onMeasure(int ws, int hs) {           // long lists scroll inside half the screen
                int max = getResources().getDisplayMetrics().heightPixels / 2;
                super.onMeasure(ws, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        sv.addView(list);
        col.addView(sv, Ui.fill());
        GradientDrawable bg = Ui.box(this, PANEL, EDGE, 14);
        col.setBackground(bg);
        col.setClipToOutline(true);
        col.setElevation(Ui.dp(this, 12));
        col.setClickable(true);                                             // a tap on the heading doesn't close it
        return col;
    }

    private View row(Logic.Item it, Logic.Code c, boolean on) {
        LinearLayout wrap = Ui.column(this);
        View rule = new View(this);
        rule.setBackgroundColor(RULE);
        wrap.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1))));
        LinearLayout r = Ui.row(this);
        r.setMinimumHeight(Ui.dp(this, 50));
        r.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        r.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), new ColorDrawable(on ? 0x217FB2FF : 0), new ColorDrawable(0xFFFFFFFF)));
        ImageView ck = new ImageView(this);
        ck.setImageResource(R.drawable.check);
        ck.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18));
        cl.rightMargin = Ui.dp(this, 7);
        r.addView(ck, cl);
        r.addView(Ui.text(this, Logic.rowLabel(c, it.codes()), 15, Ui.TEXT, true), Ui.weight());
        TextView code = Ui.text(this, c.code.isEmpty() ? "\u2014" : c.code, c.code.length() > 8 ? 16 : 20, c.code.isEmpty() ? Ui.MUTED : Ui.TEXT, true);
        code.setLetterSpacing(c.code.length() > 8 ? 0.02f : 0.1f);
        code.setFontFeatureSettings("tnum");
        code.setGravity(Gravity.END);
        code.setMaxWidth(Ui.dp(this, 200));
        code.setMaxLines(2);
        code.setEllipsize(TextUtils.TruncateAt.END);
        code.setPadding(Ui.dp(this, 10), 0, 0, 0);
        r.addView(code, Ui.wrap());
        r.setOnClickListener(v -> {
            Api.savePick(this, it, c);
            FlightWidget.update(this);
            close();
        });
        wrap.addView(r, Ui.fill());
        return wrap;
    }

    private void close() {
        finish();
        overridePendingTransition(0, 0);
    }

    /** Dims the Home Screen except the widget's own strip, and lights the gate box's edge. */
    private static final class Dim extends FrameLayout {
        Rect lit;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dim(Context c) { super(c); setWillNotDraw(false); }

        @Override
        protected void onDraw(Canvas g) {
            super.onDraw(g);
            p.setStyle(Paint.Style.FILL);
            p.setColor(SCRIM);
            if (lit == null) { g.drawRect(0, 0, getWidth(), getHeight(), p); return; }
            int top = lit.top - Ui.dp(getContext(), 32), bottom = lit.bottom + Ui.dp(getContext(), 6);
            g.drawRect(0, 0, getWidth(), top, p);
            g.drawRect(0, bottom, getWidth(), getHeight(), p);
            float e = Ui.dp(getContext(), 1.5f), rad = Ui.dp(getContext(), 5);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(e);
            p.setColor(BLUE);
            g.drawRoundRect(lit.left + e / 2, lit.top + e / 2, lit.right - e / 2, lit.bottom - e / 2, rad, rad, p);
        }
    }
}
