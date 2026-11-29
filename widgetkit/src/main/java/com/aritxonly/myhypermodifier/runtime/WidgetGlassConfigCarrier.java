package com.aritxonly.myhypermodifier;

import android.app.BroadcastOptions;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Publishes the widget glass configuration from the scoped SystemUI process to the launcher's
 * native widget runtime.
 *
 * <p>The native library loaded in {@code com.miui.home} only accepts the MIUI gesture broadcast
 * carrier, and SystemUI is the only scoped process that may send it. It packs the same schema as
 * the previous modifier module: three rule sets (targets, clock targets, per-target styles) as
 * length-prefixed little-endian char words, plus the on/off flows. The launcher persists the
 * payload into its own cache, so a launcher restart restores the selection without another send.
 */
final class WidgetGlassConfigCarrier {
    private static final String TAG = "MHM小组件";
    private static final String ACTION = "com.android.systemui.fsgesture";
    private static final String LAUNCHER = "com.miui.home";
    private static final String PACKAGE = "com.android.systemui";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int STARTUP_ATTEMPTS = 10;
    private static Context context;
    private static SharedPreferences preferences;
    private static SharedPreferences.OnSharedPreferenceChangeListener listener;
    private static int attempts;
    private static volatile java.util.Map<String, ?> snapshot = java.util.Collections.emptyMap();

    private static boolean bool(String key, boolean fallback) {
        Object value = snapshot.get(key);
        return value instanceof Boolean ? (Boolean) value : fallback;
    }

    private static String text(String key, String fallback) {
        Object value = snapshot.get(key);
        return value instanceof String ? (String) value : fallback;
    }

    private static final Runnable PUBLISH = new Runnable() {
        @Override
        public void run() {
            Context current = context;
            if (current == null) return;
            try {
                boolean module = bool("module_hooks_enabled", true);
                boolean glass = module && bool("widget_glass_enabled", false);
                Intent intent = new Intent(ACTION).setPackage(LAUNCHER);
                intent.putExtra("mhm_desktop_clock_control", true);
                intent.putExtra("mhm_status_reader_uid", android.os.Process.myUid());
                intent.putExtra("mhm_desktop_clock_enabled", false);
                intent.putExtra("mhm_clock_tuning_v1", 12 | (36 << 6));
                intent.putExtra("mhm_clock_blur", false);
                intent.putExtra("mhm_clock_soft_glass", false);
                intent.putExtra("mhm_fold_portrait_dual_page", false);
                intent.putExtra("mhm_fold_icon_percent", 100);
                intent.putExtra("mhm_desktop_search_4x7", false);
                intent.putExtra("mhm_android_widget_stack", false);
                intent.putExtra("mhm_android_widget_glass", glass);
                intent.putExtra("mhm_deadliner_clock_glass", false);
                packed(intent, "mhm_widget_rules_size", "mhm_widget_rule_",
                        AndroidWidgetGlassPolicy.encode(AndroidWidgetGlassPolicy.targets(
                                text(AndroidWidgetGlassPolicy.KEY, AndroidWidgetGlassPolicy.DEFAULT_TARGETS))));
                packed(intent, "mhm_clock_glass_rules_size", "mhm_clock_glass_rule_",
                        AndroidWidgetGlassPolicy.encode(AndroidWidgetGlassPolicy.targets(
                                text(AndroidWidgetGlassPolicy.CLOCK_STYLE_KEY, AndroidWidgetGlassPolicy.DEFAULT_TARGETS))));
                packed(intent, "mhm_glass_styles_size", "mhm_glass_style_",
                        WidgetGlassStyles.encode(WidgetGlassStyles.parse(text(WidgetGlassStyles.KEY, ""))));
                current.sendBroadcast(intent, null,
                        BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle());
                Log.i(TAG, "glass config published glass=" + glass);
            } catch (Throwable error) {
                Log.w(TAG, "glass config publish failed", error);
            }
            if (attempts++ < STARTUP_ATTEMPTS) MAIN.postDelayed(this, 2000L);
        }
    };

    private WidgetGlassConfigCarrier() {}

    static void attach(Context value) {
        if (value == null) return;
        MAIN.post(() -> {
            context = value.getApplicationContext() != null ? value.getApplicationContext() : value;
            Log.i(TAG, "glass carrier attached pkg=" + context.getPackageName());
            publishSoon();
        });
    }

    static void setSnapshot(java.util.Map<String, ?> values) {
        snapshot = values == null ? java.util.Collections.emptyMap() : new java.util.HashMap<>(values);
        Log.i(TAG, "glass snapshot " + snapshot.size());
        publishSoon();
    }

    static void setPreferences(SharedPreferences value) {
        MAIN.post(() -> {
            if (preferences == value) return;
            if (preferences != null && listener != null)
                preferences.unregisterOnSharedPreferenceChangeListener(listener);
            preferences = value;
            if (value != null) {
                snapshot = new java.util.HashMap<>(value.getAll());
                listener = (prefs, key) -> {
                    if ("module_hooks_enabled".equals(key) || "widget_glass_enabled".equals(key)
                            || AndroidWidgetGlassPolicy.KEY.equals(key)
                            || AndroidWidgetGlassPolicy.CLOCK_STYLE_KEY.equals(key)
                            || WidgetGlassStyles.KEY.equals(key)) publishSoon();
                };
                value.registerOnSharedPreferenceChangeListener(listener);
            }
            publishSoon();
        });
    }

    static void publishSoon() {
        attempts = 0;
        MAIN.removeCallbacks(PUBLISH);
        MAIN.post(PUBLISH);
    }

    private static void packed(Intent intent, String sizeKey, String wordPrefix, String text) {
        intent.putExtra(sizeKey, text.length());
        for (int offset = 0; offset < text.length(); offset += 4) {
            int word = 0;
            for (int i = 0; i < 4 && offset + i < text.length(); i++) word |= text.charAt(offset + i) << (i * 8);
            intent.putExtra(wordPrefix + offset / 4, word);
        }
    }
}
