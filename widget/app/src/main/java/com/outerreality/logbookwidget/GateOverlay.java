package com.outerreality.logbookwidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.WindowManager;

/**
 * Shows the gate codes panel as a window over the Home Screen (needs "Display Over Other Apps"). No app screen opens, so
 * the Home Screen stays in view. One at a time; it goes on a tap outside, Back, Home, the screen turning off, or after a
 * minute.
 */
final class GateOverlay {
    private GateOverlay() {}

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final Runnable TIMEOUT = GateOverlay::close;
    private static PanelView view;
    private static Context app;
    private static BroadcastReceiver gone;

    static boolean allowed(Context c) { return Settings.canDrawOverlays(c); }

    /** On the main thread (from the widget's tap). */
    static void show(Context c, String id, Rect box) {
        close();
        Logic.Item it = PanelView.find(c, id);
        if (it == null || !allowed(c)) { FlightWidget.update(c); return; }
        app = c.getApplicationContext();
        PanelView v = new PanelView(new ContextThemeWrapper(app, R.style.App), it, box, false, GateOverlay::close);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setFitInsetsTypes(0);                                    // the whole screen, so the box's place matches
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setTitle("Gate Codes");
        try {
            app.getSystemService(WindowManager.class).addView(v, lp);
        } catch (Exception e) {                                      // permission taken away a moment ago: the screen version next time
            FlightWidget.update(c);
            return;
        }
        view = v;
        v.requestFocus();
        gone = new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) { close(); }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction("android.intent.action.CLOSE_SYSTEM_DIALOGS");   // Home and Recents
        try { app.registerReceiver(gone, f, 2 /* RECEIVER_EXPORTED */); } catch (Exception e) { gone = null; }
        UI.postDelayed(TIMEOUT, 60000);
    }

    static void close() {
        UI.removeCallbacks(TIMEOUT);
        if (gone != null) { try { app.unregisterReceiver(gone); } catch (Exception e) { /* already gone */ } gone = null; }
        PanelView v = view;
        view = null;
        if (v != null) { try { app.getSystemService(WindowManager.class).removeView(v); } catch (Exception e) { /* already gone */ } }
    }
}
