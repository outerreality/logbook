package com.outerreality.logbookwidget;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;

/**
 * The gate codes panel as a screen of its own: only used until "Display Over Other Apps" is allowed (GateOverlay). The
 * phone's launcher hides the Home Screen behind any app screen a widget opens, so this one is black with a copy of the
 * widget's lines where they were.
 */
public class GatePanel extends Activity {
    static final String EXTRA_ID = "id";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
        Logic.Item it = PanelView.find(this, getIntent().getStringExtra(EXTRA_ID));
        if (it == null) { FlightWidget.update(this); finish(); return; }
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setBackgroundDrawable(new ColorDrawable(0));
        setContentView(new PanelView(this, it, getIntent().getSourceBounds(), true, () -> { finish(); overridePendingTransition(0, 0); }));
    }
}
