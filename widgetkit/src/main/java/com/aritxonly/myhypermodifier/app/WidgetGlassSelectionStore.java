package com.aritxonly.myhypermodifier;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.util.Log;

import com.aritxonly.myhypermodifier.runtime.GlassRefreshRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-app and per-widget glass switches of the standalone widget module.
 *
 * <p>The selection is stored in the same encoding the previous modifier module used
 * ({@link WidgetGlassStyles}), so both implementations stay interchangeable: one line per target
 * ({@code package}, {@code package/class} or {@code package/class#id}) and a numeric mode.
 * The provider side reads these values from {@code android_widget_glass_styles}; the default
 * target list stays {@code *} so untouched widgets keep the module's default material.
 */
public final class WidgetGlassSelectionStore {
    public static final String STYLES_KEY = WidgetGlassStyles.KEY;
    private static final String SETTINGS_FILE = WidgetKitApplication.SETTINGS_FILE;
    private static final String TAG = "MHM玻璃设置";

    public static final class WidgetEntry {
        public final ComponentName provider;
        public final String label;

        WidgetEntry(ComponentName provider, String label) {
            this.provider = provider;
            this.label = label;
        }
    }

    public static final class AppEntry {
        public final String packageName;
        public final String label;
        public final List<WidgetEntry> widgets = new ArrayList<>();

        AppEntry(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    private WidgetGlassSelectionStore() {}

    public static Map<String, Integer> rules(Context context) {
        return WidgetGlassStyles.parse(preferences(context).getString(STYLES_KEY, ""));
    }

    /** Material of one app row: an explicit app/provider rule wins, otherwise the module default. */
    public static int appMode(Context context, AppEntry app) {
        Map<String, Integer> rules = rules(context);
        Integer explicit = rules.get(app.packageName);
        if (explicit != null) return explicit;
        return WidgetGlassStyles.OFF;
    }

    public static int widgetMode(Context context, AppEntry app, WidgetEntry widget) {
        Map<String, Integer> rules = rules(context);
        Integer explicit = rules.get(app.packageName + "/" + widget.provider.getClassName());
        if (explicit != null) return explicit;
        Integer appRule = rules.get(app.packageName);
        return appRule != null ? appRule : WidgetGlassStyles.OFF;
    }

    /** Explicit rule of one provider, or {@code null} when the widget follows its app. */
    public static Integer widgetRule(Context context, String component) {
        return rules(context).get(component);
    }

    /** Drops a provider rule so the widget follows its app again. */
    public static void clearMode(Context context, String target) {
        Map<String, Integer> rules = rules(context);
        rules.remove(target);
        commitRules(context, rules);
        Log.i(TAG, "rules clear " + target + " size=" + rules.size());
    }

    /** Keeps every enabled app on the chosen default material; per-widget choices are left alone. */
    public static void applyDefaultMaterial(Context context, int material) {
        Map<String, Integer> rules = rules(context);
        boolean changed = false;
        for (Map.Entry<String, Integer> entry : rules.entrySet()) {
            if (entry.getKey().contains("/")) continue;             // widget rule: explicit choice
            if (entry.getValue() == WidgetGlassStyles.OFF) continue; // app switched off on purpose
            entry.setValue(material);
            changed = true;
        }
        if (!changed) return;
        commitRules(context, rules);
        Log.i(TAG, "rules default material " + material + " size=" + rules.size());
    }

    /** Writes one target's rule and never touches another target's rule. */
    public static void setMode(Context context, String target, int mode) {
        Map<String, Integer> rules = rules(context);
        // Only this exact target (plus any per-instance rules below it) may be rewritten; an app
        // switch must not silently wipe the widget switches the user already customised.
        rules.keySet().removeIf(key -> key.equals(target) || key.startsWith(target + "#"));
        // Every explicit choice is stored, including 1 (system material) and 0 (off): with the
        // app default now OFF, "no rule" means "follow app", so dropping 1 would undo a switch.
        rules.put(target, mode);
        commitRules(context, rules);
        Log.i(TAG, "rules " + target + "=" + mode + " size=" + rules.size());
    }

    /** Persists the rules synchronously and asks SystemUI to republish them right away, so the
     *  launcher's cached copy never lags behind the switches shown on screen. */
    private static void commitRules(Context context, Map<String, Integer> rules) {
        preferences(context).edit().putString(STYLES_KEY, WidgetGlassStyles.encode(rules)).commit();
        GlassRefreshRequest.send(context);
    }

    /** Every installed package that exposes an AppWidget provider, ordered by label. */
    public static List<AppEntry> apps(Context context) {
        PackageManager manager = context.getPackageManager();
        Intent intent = new Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        List<ResolveInfo> receivers = manager.queryBroadcastReceivers(intent, PackageManager.GET_META_DATA);
        Map<String, AppEntry> entries = new LinkedHashMap<>();
        for (ResolveInfo resolve : receivers) {
            if (resolve.activityInfo == null || resolve.activityInfo.packageName == null) continue;
            String packageName = resolve.activityInfo.packageName;
            if (context.getPackageName().equals(packageName)) continue;
            try {
                android.content.pm.ActivityInfo info = manager.getReceiverInfo(
                        new ComponentName(packageName, resolve.activityInfo.name), PackageManager.GET_META_DATA);
                if (info.metaData == null || !info.metaData.containsKey("android.appwidget.provider")) continue;
                AppEntry entry = entries.get(packageName);
                if (entry == null) {
                    String label;
                    try {
                        label = manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString();
                    } catch (PackageManager.NameNotFoundException missing) {
                        label = packageName;
                    }
                    entry = new AppEntry(packageName, label);
                    entries.put(packageName, entry);
                }
                String widgetLabel = info.loadLabel(manager).toString();
                entry.widgets.add(new WidgetEntry(new ComponentName(packageName, info.name), widgetLabel));
            } catch (Throwable ignored) {
                // A receiver that cannot be resolved is not a usable provider.
            }
        }
        List<AppEntry> result = new ArrayList<>(entries.values());
        result.sort((left, right) -> left.label.compareToIgnoreCase(right.label));
        return result;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(SETTINGS_FILE, Context.MODE_PRIVATE);
    }
}


