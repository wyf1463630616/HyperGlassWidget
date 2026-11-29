package com.aritxonly.myhypermodifier;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Process-local snapshot of this module's own switches.
 *
 * <p>Deliberately independent from the older combined module: every key is either owned by
 * {@code com.aritxonly.hyperwidgetkit} or read as a legacy alias, never through another module's
 * settings object.
 */
final class ModuleSettings {
    private ModuleSettings() {}

    static volatile boolean moduleHooksEnabled = true;
    static volatile String diagnosticToken = "";
    static volatile boolean androidWidgetGlassEnabled = false;
    static volatile String androidWidgetGlassStyles = "";
    static volatile boolean androidWidgetClockGlassEnabled = false;
    static volatile String androidWidgetClockGlassTargets = "*";
    static volatile String androidWidgetGlassTargets = AndroidWidgetGlassPolicy.DEFAULT_TARGETS;
    /** 1 = system advanced material, 2 = clear glass. */
    static volatile int androidWidgetGlassMaterial = WidgetGlassStyles.TINTED;

    private static volatile SharedPreferences preferences;
    private static volatile java.util.Map<String, ?> values = java.util.Collections.emptyMap();

    static void setRemotePreferences(SharedPreferences value) {
        preferences = value;
        if (value != null) apply(value);
    }

    /** Fallback source: legacy {@code XSharedPreferences}, used when the remote bridge yields nothing. */
    static boolean applyValues(java.util.Map<String, ?> source) {
        if (source == null || source.isEmpty()) return false;
        values = source;
        moduleHooksEnabled = bool(source, "widgetkit_enabled", bool(source, "module_hooks_enabled", true));
        androidWidgetGlassEnabled = bool(source, "widget_glass_enabled", bool(source, "deadliner_widget_glass_enabled", false));
        androidWidgetGlassStyles = text(source, WidgetGlassStyles.KEY, "");
        androidWidgetGlassTargets = text(source, AndroidWidgetGlassPolicy.KEY, AndroidWidgetGlassPolicy.DEFAULT_TARGETS);
        androidWidgetGlassMaterial = integer(source, "widget_glass_material", WidgetGlassStyles.TINTED);
        androidWidgetClockGlassEnabled = bool(source, "widget_clock_glass_enabled", bool(source, "deadliner_clock_glass_experiment", false));
        androidWidgetClockGlassTargets = text(source, AndroidWidgetGlassPolicy.CLOCK_STYLE_KEY, "*");
        diagnosticToken = text(source, "diagnostic_token", "");
        return true;
    }

    static boolean hasValues() { return !values.isEmpty(); }

    /** Until a snapshot is readable the module cannot know the switch, so glass stays on. */
    static boolean glassEnabled() {
        return values.isEmpty() ? true : androidWidgetGlassEnabled;
    }

    /** Pulls a snapshot from this module's own provider; the only bridge that survives a
     *  libxposed build whose remote preferences come back empty. */
    static boolean refreshFromProvider(Context context) {
        if (context == null) return false;
        try {
            android.os.Bundle bundle = context.getContentResolver().call(
                    android.net.Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".settings"),
                    "snapshot", null, null);
            if (bundle == null) return false;
            java.util.Map<String, Object> snapshot = new java.util.HashMap<>();
            for (String key : bundle.keySet()) snapshot.put(key, bundle.get(key));
            return applyValues(snapshot);
        } catch (Throwable error) {
            android.util.Log.w("MHM小组件", "settings snapshot failed", error);
            return false;
        }
    }

    private static boolean bool(java.util.Map<String, ?> source, String key, boolean fallback) {
        Object value = source.get(key);
        return value instanceof Boolean ? (Boolean) value : fallback;
    }

    private static int integer(java.util.Map<String, ?> source, String key, int fallback) {
        Object value = source.get(key);
        return value instanceof Integer ? (Integer) value : fallback;
    }

    private static String text(java.util.Map<String, ?> source, String key, String fallback) {
        Object value = source.get(key);
        return value instanceof String ? (String) value : fallback;
    }

    static void markLoaded(Context context) {
        SharedPreferences value = preferences;
        if (value != null) apply(value);
    }

    /** Cheap refresh; safe to call from Hook callbacks. */
    static void ensureLoaded() {
        SharedPreferences value = preferences;
        if (value != null) apply(value);
    }

    private static void apply(SharedPreferences value) {
        moduleHooksEnabled = value.getBoolean("widgetkit_enabled",
                value.getBoolean("module_hooks_enabled", true));
        androidWidgetGlassEnabled = value.getBoolean("widget_glass_enabled",
                value.getBoolean("deadliner_widget_glass_enabled", false));
        androidWidgetGlassStyles = string(value, WidgetGlassStyles.KEY, "");
        androidWidgetGlassTargets = string(value, AndroidWidgetGlassPolicy.KEY,
                AndroidWidgetGlassPolicy.DEFAULT_TARGETS);
        androidWidgetClockGlassEnabled = value.getBoolean("widget_clock_glass_enabled",
                value.getBoolean("deadliner_clock_glass_experiment", false));
        androidWidgetClockGlassTargets = string(value, AndroidWidgetGlassPolicy.CLOCK_STYLE_KEY, "*");
        androidWidgetGlassMaterial = value.getInt("widget_glass_material", WidgetGlassStyles.TINTED);
        diagnosticToken = string(value, "diagnostic_token", "");
    }

    private static String string(SharedPreferences value, String key, String fallback) {
        String result = value.getString(key, null);
        return result == null ? fallback : result;
    }
}


