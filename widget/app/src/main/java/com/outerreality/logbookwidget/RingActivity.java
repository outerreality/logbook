package com.outerreality.logbookwidget;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The ringing screen: which alarm, the time, Snooze and Stop. Over the lock screen, and turns the screen on. */
public class RingActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable closer = this::finishAndRemoveTask;
    private TextView title, time, sub;
    private String slot = AlarmSetter.TEST;

    static Intent intent(Context c, String slot) {
        return new Intent(c, RingActivity.class).putExtra(AlarmSetter.EXTRA, slot)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }

    static void open(Context c, String slot) {
        try { c.startActivity(intent(c, slot)); } catch (Exception e) { /* the notification opens it */ }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        LinearLayout col = Ui.column(this);
        col.setBackgroundColor(Ui.BG);
        col.setFitsSystemWindows(true);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout box = Ui.column(this);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 110), Ui.dp(this, 22), Ui.dp(this, 28));
        title = mid(21, 0xFF6CB6FF, true);
        box.addView(title, Ui.fill());
        time = mid(100, Ui.TEXT, true);
        time.setFontFeatureSettings("tnum");
        time.setIncludeFontPadding(false);
        time.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        box.addView(time, Ui.fill());
        sub = mid(17, Ui.MUTED, false);
        box.addView(sub, Ui.fill());
        box.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        Button snooze = big("Snooze 10 Min", false), stop = big("Stop", true);
        snooze.setOnClickListener(v -> AlarmSetter.snooze(this, slot, false));
        stop.setOnClickListener(v -> AlarmSetter.stop(this, slot));
        LinearLayout.LayoutParams lp = Ui.fill();
        lp.topMargin = Ui.dp(this, 12);
        box.addView(snooze, Ui.fill());
        box.addView(stop, lp);
        col.addView(box, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        setContentView(col);
        show(getIntent());
    }

    private TextView mid(float sp, int color, boolean bold) {
        TextView t = Ui.text(this, "", sp, color, bold);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        return t;
    }

    private Button big(String s, boolean primary) {
        Button b = Ui.button(this, s, primary);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 22 : 20);
        b.setMinHeight(Ui.dp(this, 92));
        return b;
    }

    private void show(Intent i) {
        String s = i == null ? null : i.getStringExtra(AlarmSetter.EXTRA);
        if (s != null) slot = s;
        title.setText(AlarmSetter.title(slot));
        sub.setText(AlarmSetter.load(this, slot).sub);
        tick();
    }

    private void tick() {
        ui.removeCallbacksAndMessages(null);
        time.setText(AlarmSetter.hm(System.currentTimeMillis()));
        ui.postDelayed(this::tick, 1000);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); show(i); }

    @Override
    protected void onResume() {
        super.onResume();
        Ringer.onEnd = closer;
        if (Ringer.slot() == null) finishAndRemoveTask();             // stopped from the notification meanwhile
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (Ringer.onEnd == closer) Ringer.onEnd = null;
        super.onDestroy();
    }

    @Override public void onBackPressed() { /* Snooze or Stop */ }
}
