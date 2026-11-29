package com.aritxonly.myhypermodifier;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Receives rare hook failures from the hooked processes; nothing else happens here. */
public final class WidgetKitDiagnosticReceiver extends BroadcastReceiver {
    public static final String TAG = "MHM小组件";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String detail = intent.getStringExtra("detail");
        Log.w(TAG, "Diagnostic: " + intent.getStringExtra("feature") + " " + (detail == null ? "" : detail));
    }
}
