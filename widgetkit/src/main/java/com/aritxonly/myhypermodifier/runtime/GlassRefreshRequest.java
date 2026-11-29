package com.aritxonly.myhypermodifier.runtime;

import android.content.Context;
import android.content.Intent;

/** Lets the settings page ask SystemUI to republish from the provider snapshot immediately. */
public final class GlassRefreshRequest {
    public static final String ACTION = "com.aritxonly.hyperwidgetkit.REFRESH_GLASS";
    private static final String SYSTEM_UI = "com.android.systemui";

    private GlassRefreshRequest() {}

    public static void send(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent(ACTION).setPackage(SYSTEM_UI);
            context.sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }
}
