package com.aritxonly.myhypermodifier;

import android.app.Application;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.Map;
import java.util.Set;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * Companion application shell.
 *
 * <p>Besides hosting the settings UI it mirrors {@code modifier_settings} into LSPosed's own
 * remote preference store. Hooked processes cannot resolve a cross-package ContentProvider
 * (package visibility hides our authority), and the legacy {@code XSharedPreferences} class is
 * missing from this framework build, so the LSPosed store is the only bridge that reaches them.
 */
public final class WidgetKitApplication extends Application
        implements XposedServiceHelper.OnServiceListener {
    public static final String SETTINGS_FILE = "modifier_settings";
    private static final String TAG = "MHM小组件";
    private static volatile XposedService service;

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
        WidgetGlassConfigCarrier.attach(this);
        WidgetGlassConfigCarrier.setPreferences(getSharedPreferences(SETTINGS_FILE, MODE_PRIVATE));
        getSharedPreferences(SETTINGS_FILE, MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener((preferences, key) -> sync());
    }

    @Override
    public void onServiceBind(XposedService bound) {
        service = bound;
        sync();
    }

    @Override
    public void onServiceDied(XposedService died) {
        service = null;
    }

    /** Mirrors the whole settings file so every remote key stays in sync with the UI. */
    public static void sync() {
        XposedService bound = service;
        if (bound == null) return;
        Application application = current();
        if (application == null) return;
        try {
            SharedPreferences source = application.getSharedPreferences(SETTINGS_FILE, MODE_PRIVATE);
            SharedPreferences remote = bound.getRemotePreferences(SETTINGS_FILE);
            Map<String, ?> snapshot = source.getAll();
            Map<String, ?> previous = remote.getAll();
            SharedPreferences.Editor editor = remote.edit();
            boolean changed = false;
            for (String key : previous.keySet()) {
                if (!snapshot.containsKey(key)) {
                    editor.remove(key);
                    changed = true;
                }
            }
            for (Map.Entry<String, ?> entry : snapshot.entrySet()) {
                Object value = entry.getValue();
                if (previous.containsKey(entry.getKey()) && equal(previous.get(entry.getKey()), value)) continue;
                put(editor, entry.getKey(), value);
                changed = true;
            }
            if (!changed) return;
            if (editor.commit()) {
                Log.i(TAG, "remote prefs mirrored keys=" + snapshot.size());
            } else {
                Log.w(TAG, "remote prefs mirror rejected");
            }
        } catch (Throwable error) {
            Log.w(TAG, "remote prefs mirror unavailable", error);
        }
    }

    private static Application current() {
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            Object application = thread.getDeclaredMethod("currentApplication").invoke(null);
            return application instanceof Application ? (Application) application : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean equal(Object left, Object right) {
        return left == null ? right == null : left.equals(right);
    }

    private static void put(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
        else if (value instanceof Float) editor.putFloat(key, (Float) value);
        else if (value instanceof Integer) editor.putInt(key, (Integer) value);
        else if (value instanceof Long) editor.putLong(key, (Long) value);
        else if (value instanceof String) editor.putString(key, (String) value);
        else if (value instanceof Set) {
            @SuppressWarnings("unchecked")
            Set<String> strings = (Set<String>) value;
            editor.putStringSet(key, strings);
        }
    }
}
