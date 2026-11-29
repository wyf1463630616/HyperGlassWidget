package com.aritxonly.myhypermodifier.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.util.Map;

/**
 * Read-only snapshot of this module's switches for hooked processes.
 *
 * <p>LSPosed builds whose remote-preferences bridge returns an empty map leave hooked apps unable
 * to see {@code widget_glass_enabled}; the settings page keeps writing the normal
 * {@code modifier_settings} file, and hook processes pull a copy through {@link #call}. Nothing
 * here writes user data.
 */
public final class WidgetKitSettingsProvider extends ContentProvider {
    public static final String METHOD_SNAPSHOT = "snapshot";

    private static final String SETTINGS_FILE = "modifier_settings";

    public static Uri uri(Context context) {
        return Uri.parse("content://" + context.getPackageName() + ".settings");
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle result = new Bundle();
        if (!METHOD_SNAPSHOT.equals(method)) return result;
        Context context = getContext();
        if (context == null) return result;
        SharedPreferences preferences = context.getSharedPreferences(SETTINGS_FILE, Context.MODE_PRIVATE);
        android.util.Log.i("MHM小组件", "provider snapshot keys=" + preferences.getAll());
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Boolean) result.putBoolean(entry.getKey(), (Boolean) value);
            else if (value instanceof String) result.putString(entry.getKey(), (String) value);
            else if (value instanceof Integer) result.putInt(entry.getKey(), (Integer) value);
            else if (value instanceof Long) result.putLong(entry.getKey(), (Long) value);
            else if (value instanceof Float) result.putFloat(entry.getKey(), (Float) value);
        }
        return result;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
