package com.outerreality.logbookwidget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * The gate codes panel itself: every code at the airport, the one in use checked, right under the widget's gate box.
 * Tapping one puts it on the widget (kept for that flight unless the gate changes afterward); tapping anywhere else, or
 * Back, closes it. Shown over the Home Screen by GateOverlay, or (without that permission) by the GatePanel screen.
 */
final class PanelView extends FrameLayout {
    static final int BLUE = 0xFF7FB2FF, PANEL = 0xFF1C2029, EDGE = 0xFF363E4B, RULE = 0xFF2A303B, SCRIM = 0x8C000000;

    private final Rect box;           // the gate box on the screen (from the Home Screen), or null
    private final Runnable close;
    private final boolean solid;      // no Home Screen behind: a black screen with a copy of the widget
    private final View panel;
    private View copy;
    private Rect lit;
    private boolean hadFocus;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** The flight whose gate box was tapped, if it still has codes to choose from. */
    static Logic.Item find(Context c, String id) {
        for (Logic.Item x : Api.items(c, System.currentTimeMillis())) if (x.id().equals(id) && x.codes().size() > 1) return x;
        return null;
    }

    PanelView(Context c, Logic.Item it, Rect bounds, boolean solid, Runnable close) {
        super(c);
        this.close = close;
        this.solid = solid;
        box = bounds == null || bounds.isEmpty() ? null : bounds;
        setWillNotDraw(false);
        setFocusableInTouchMode(true);
        setOnClickListener(v -> close.run());
        if (solid && box != null) {
            copy = FlightWidget.copy(c, this);
            if (copy != null) addView(copy);
        }
        Logic.Code pick = Api.pick(c, it), now = pick != null ? pick : it.auto();
        panel = build(it, now);
        addView(panel, new LayoutParams(width(it.codes()), LayoutParams.WRAP_CONTENT));
        panel.setAlpha(0f);
        panel.animate().alpha(1f).setDuration(120).start();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        place();
    }

    /** Under the gate box; above it when there's no room below; in the middle when the box's place isn't known. */
    private void place() {
        int[] at = new int[2];
        getLocationOnScreen(at);
        WindowInsets in = getRootWindowInsets();
        int top = 0, bottom = 0;
        if (in != null) {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = i.top; bottom = i.bottom;
        }
        int m = Ui.dp(getContext(), 12), gap = Ui.dp(getContext(), 9), w = panel.getWidth(), h = panel.getHeight();
        int minY = top + m, maxY = getHeight() - bottom - m - h;
        int x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
        if (box != null) {
            Rect r = new Rect(box);
            r.offset(-at[0], -at[1]);
            lit = r;
            x = r.left;
            y = r.bottom + gap;
            if (y > maxY && r.top - gap - h >= minY) y = r.top - gap - h;
            if (copy != null) {                                   // the copy's gate box goes exactly where the real one is
                View g = copy.findViewById(R.id.gate);
                int gx = 0, gy = 0;
                for (View v = g; v != null && v != copy; v = (View) v.getParent()) { gx += v.getLeft(); gy += v.getTop(); }
                copy.setX(r.left - gx);
                copy.setY(r.top - gy);
            }
            invalidate();
        }
        panel.setX(Math.max(m, Math.min(x, getWidth() - m - w)));
        panel.setY(Math.max(minY, Math.min(y, maxY)));
    }

    /** Dims the Home Screen except the widget's own strip, and lights the gate box's edge. */
    @Override
    protected void onDraw(Canvas g) {
        super.onDraw(g);
        p.setStyle(Paint.Style.FILL);
        p.setColor(solid ? 0xFF000000 : SCRIM);
        if (lit == null || solid) g.drawRect(0, 0, getWidth(), getHeight(), p);
        else {
            g.drawRect(0, 0, getWidth(), lit.top - Ui.dp(getContext(), 32), p);
            g.drawRect(0, lit.bottom + Ui.dp(getContext(), 6), getWidth(), getHeight(), p);
        }
        if (lit == null) return;
        float e = Ui.dp(getContext(), 1.5f), rad = Ui.dp(getContext(), 5);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(e);
        p.setColor(BLUE);
        g.drawRoundRect(lit.left + e / 2, lit.top + e / 2, lit.right - e / 2, lit.bottom - e / 2, rad, rad, p);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) close.run(); return true; }
        return super.dispatchKeyEvent(e);
    }

    /** The notification shade, another app or the lock screen came up: the panel goes. */
    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) hadFocus = true;
        else if (hadFocus) close.run();
    }

    /** Wider when a code is long ("Hold 2 And 4, Then 351"). */
    private int width(List<Logic.Code> codes) {
        int longest = 0;
        for (Logic.Code c : codes) longest = Math.max(longest, c.code.length());
        int max = getResources().getDisplayMetrics().widthPixels - Ui.dp(getContext(), 40);
        return Math.min(max, Ui.dp(getContext(), longest > 8 ? 340 : 256));
    }

    private View build(Logic.Item it, Logic.Code now) {
        LinearLayout col = Ui.column(getContext());
        TextView head = Ui.text(getContext(), it.airport() + " Gate Codes", 12.5f, Ui.MUTED, true);
        head.setPadding(Ui.dp(getContext(), 16), Ui.dp(getContext(), 11), Ui.dp(getContext(), 16), Ui.dp(getContext(), 8));
        col.addView(head);
        LinearLayout list = Ui.column(getContext());
        for (Logic.Code c : it.codes()) list.addView(row(it, c, Logic.same(c, now)), Ui.fill());
        ScrollView sv = new ScrollView(getContext()) {
            @Override protected void onMeasure(int ws, int hs) {           // long lists scroll inside half the screen
                int max = getResources().getDisplayMetrics().heightPixels / 2;
                super.onMeasure(ws, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        sv.addView(list);
        col.addView(sv, Ui.fill());
        GradientDrawable bg = Ui.box(getContext(), PANEL, EDGE, 14);
        col.setBackground(bg);
        col.setClipToOutline(true);
        col.setElevation(Ui.dp(getContext(), 12));
        col.setClickable(true);                                             // a tap on the heading doesn't close it
        return col;
    }

    private View row(Logic.Item it, Logic.Code c, boolean on) {
        LinearLayout wrap = Ui.column(getContext());
        View rule = new View(getContext());
        rule.setBackgroundColor(RULE);
        wrap.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(getContext(), 1))));
        LinearLayout r = Ui.row(getContext());
        r.setMinimumHeight(Ui.dp(getContext(), 50));
        r.setPadding(Ui.dp(getContext(), 12), Ui.dp(getContext(), 6), Ui.dp(getContext(), 16), Ui.dp(getContext(), 6));
        r.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), new ColorDrawable(on ? 0x217FB2FF : 0), new ColorDrawable(0xFFFFFFFF)));
        ImageView ck = new ImageView(getContext());
        ck.setImageResource(R.drawable.check);
        ck.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(getContext(), 18), Ui.dp(getContext(), 18));
        cl.rightMargin = Ui.dp(getContext(), 7);
        r.addView(ck, cl);
        r.addView(Ui.text(getContext(), Logic.rowLabel(c, it.codes()), 15, Ui.TEXT, true), Ui.weight());
        TextView code = Ui.text(getContext(), c.code.isEmpty() ? "\u2014" : c.code, c.code.length() > 8 ? 16 : 20, c.code.isEmpty() ? Ui.MUTED : Ui.TEXT, true);
        code.setLetterSpacing(c.code.length() > 8 ? 0.02f : 0.1f);
        code.setFontFeatureSettings("tnum");
        code.setGravity(Gravity.END);
        code.setMaxWidth(Ui.dp(getContext(), 200));
        code.setMaxLines(2);
        code.setEllipsize(TextUtils.TruncateAt.END);
        code.setPadding(Ui.dp(getContext(), 10), 0, 0, 0);
        r.addView(code, Ui.wrap());
        r.setOnClickListener(v -> {
            Api.savePick(getContext(), it, c);
            FlightWidget.update(getContext());
            close.run();
        });
        wrap.addView(r, Ui.fill());
        return wrap;
    }
}
