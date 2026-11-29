package com.aritxonly.myhypermodifier;

import android.content.SharedPreferences;
import android.util.Log;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * LSPosed entry point of the standalone widget module.
 *
 * <p>Scope: {@code com.miui.home} (glass background + host-side widget update) and
 * {@code com.miui.personalassistant} (local widget catalogue that feeds the picker).
 */
public final class MyHyperModifier extends XposedModule {
    private static final String TAG = "MHM小组件";
    private static final String SETTINGS_FILE = "modifier_settings";
    private static final String LAUNCHER = "com.miui.home";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static int carrierAttempts;
    private static boolean refreshRegistered;

    /** The settings page broadcasts after every rule change; republishing here keeps the launcher
     *  cache in step without asking the user to restart SystemUI. */
    private void registerRefreshReceiver(android.app.Application app) {
        if (refreshRegistered) return;
        refreshRegistered = true;
        try {
            android.content.IntentFilter filter =
                    new android.content.IntentFilter(com.aritxonly.myhypermodifier.runtime.GlassRefreshRequest.ACTION);
            app.registerReceiver(new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(android.content.Context context, android.content.Intent intent) {
                    java.util.Map<String, ?> fresh = providerSnapshot();
                    Log.i(TAG, "refresh requested rules=" + (fresh == null ? 0 : fresh.size()));
                    if (fresh != null && !fresh.isEmpty()) WidgetGlassConfigCarrier.setSnapshot(fresh);
                }
            }, filter, android.content.Context.RECEIVER_EXPORTED);
        } catch (Throwable error) {
            Log.w(TAG, "refresh receiver unavailable", error);
        }
    }

    private void attachGlassCarrier(String packageName) {
        if (SYSTEM_UI.equals(packageName)) {
            attachCarrierWithRetry(packageName);
        } else if (LocalWidgetCatalogHooks.PACKAGE.equals(packageName)) {
            attachInventoryWithRetry(packageName);
        }
    }

    /** The settings page sorts its lists by what already sits on the launcher; that inventory
     *  needs the assistant process, the only scoped process allowed to dump the widget service. */
    private void attachInventoryWithRetry(String packageName) {
        if (carrierAttempts++ > 40) return;
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            Object application = thread.getDeclaredMethod("currentApplication").invoke(null);
            if (!(application instanceof android.app.Application)) {
                new android.os.Handler(android.os.Looper.getMainLooper())
                        .postDelayed(() -> attachInventoryWithRetry(packageName), 250L);
                return;
            }
            DesktopWidgetInventory.attach((android.app.Application) application);
            Log.i(TAG, "inventory attached pkg=" + packageName);
        } catch (Throwable error) {
            Log.w(TAG, "inventory attach failed", error);
        }
    }

    private void attachCarrierWithRetry(String packageName) {
        if (!SYSTEM_UI.equals(packageName)) return;
        if (carrierAttempts++ > 40) return;
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            Object application = thread.getDeclaredMethod("currentApplication").invoke(null);
            if (!(application instanceof android.app.Application)) {
                // SystemUI creates its Application after the module is loaded; poll the main
                // looper until the process owns one instead of giving up on the carrier.
                new android.os.Handler(android.os.Looper.getMainLooper())
                        .postDelayed(() -> attachGlassCarrier(packageName), 250L);
                return;
            }
            android.app.Application app = (android.app.Application) application;
            WidgetGlassConfigCarrier.attach(app);
            DesktopWidgetInventory.attach(app);
            // LSPosed's remote store lags behind the settings app (it is only written when the
            // app process sees the change), so using it here republishes stale rules and can
            // overwrite a fresh publish. Always take the provider snapshot instead.
            java.util.Map<String, ?> snapshot = providerSnapshot();
            Log.i(TAG, "carrier prefs " + snapshot);
            if (!snapshot.isEmpty()) WidgetGlassConfigCarrier.setSnapshot(snapshot);
            registerRefreshReceiver(app);
        } catch (Throwable error) {
            Log.w(TAG, "glass carrier unavailable", error);
        }
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        String packageName = param.getPackageName();
        Log.i(TAG, "loaded " + packageName);
        // The assistant installs its catalogue hook from the PackageReady pass: the picker
        // repository is not resolved yet while the process is still attaching its base context.
        if (LocalWidgetCatalogHooks.PACKAGE.equals(packageName)) return;
        connectRemoteSettings();
        attachGlassCarrier(packageName);
        Log.i("MHM玻璃拦截", "loaded state hooks=" + ModuleSettings.moduleHooksEnabled
                + " values=" + ModuleSettings.hasValues() + " pkg=" + packageName);
        installGlass(packageName);
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        String packageName = param.getPackageName();
        Log.i(TAG, "ready " + packageName + " hooks=" + ModuleSettings.moduleHooksEnabled
                + " catalog=" + getRemotePreferences(SETTINGS_FILE).getBoolean("widgetkit_catalog_enabled", true));
        connectRemoteSettings();
        if (LocalWidgetCatalogHooks.PACKAGE.equals(packageName)) {
            SharedPreferences preferences = getRemotePreferences(SETTINGS_FILE);
            boolean installed = installSafely(packageName, "本地小组件目录",
                    () -> LocalWidgetCatalogHooks.install(this, param.getClassLoader(), preferences));
            Log.i(TAG, "catalog install=" + installed);
            attachInventoryWithRetry(packageName);
            return;
        }
        attachGlassCarrier(packageName);
        installGlass(packageName);
    }

    private void installGlass(String packageName) {
        // Glass is provider-side: the RemoteViews are rewritten inside the app that owns the
        // widget, not inside the launcher (which is a HyperOS Runtime process without JNI).
        if (LocalWidgetCatalogHooks.PACKAGE.equals(packageName)) return;
        // The switch snapshot is unreadable this early (no Application yet), so the hook installs
        // unconditionally and the interception decides at update time.
        Log.i("MHM玻璃拦截", "gate pkg=" + packageName + " enabled=" + ModuleSettings.androidWidgetGlassEnabled
                + " main=" + ModuleSettings.moduleHooksEnabled);
        boolean installed = installSafely(packageName, "安卓小组件玻璃背景",
                () -> AndroidWidgetGlassHooks.install(this, packageName));
        Log.i("MHM玻璃拦截", "install=" + installed + " pkg=" + packageName);
    }

    private void connectRemoteSettings() {
        try {
            SharedPreferences preferences = getRemotePreferences(SETTINGS_FILE);
            java.util.Map<String, ?> remote = preferences.getAll();
            Log.i(TAG, "remote prefs " + remote);
            ModuleSettings.setRemotePreferences(preferences);
            if (remote.isEmpty()) {
                java.util.Map<String, ?> legacy = legacyPreferences();
                Log.i(TAG, "legacy prefs " + legacy);
                if (!ModuleSettings.applyValues(legacy)) {
                    java.util.Map<String, ?> snapshot = providerSnapshot();
                    Log.i(TAG, "provider prefs " + snapshot);
                    ModuleSettings.applyValues(snapshot);
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "Remote settings unavailable", error);
        }
    }

    /** {@code de.robv.android.xposed.XSharedPreferences} bridge, alive on LSPosed builds where the
     *  libxposed remote bridge returns an empty snapshot. */
    /** Pulls the switch snapshot from this module's own provider; used when no preferences bridge
     *  hands hooked processes a usable map. */
    private java.util.Map<String, ?> providerSnapshot() {
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            android.app.Application app = (android.app.Application)
                    thread.getDeclaredMethod("currentApplication").invoke(null);
            if (app == null) return java.util.Collections.emptyMap();
            android.os.Bundle bundle = app.getContentResolver().call(
                    android.net.Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".settings"),
                    "snapshot", null, null);
            if (bundle == null) return java.util.Collections.emptyMap();
            java.util.Map<String, Object> values = new java.util.HashMap<>();
            for (String key : bundle.keySet()) values.put(key, bundle.get(key));
            return values;
        } catch (Throwable error) {
            Log.w(TAG, "provider snapshot unavailable", error);
            return java.util.Collections.emptyMap();
        }
    }

    private java.util.Map<String, ?> legacyPreferences() {
        try {
            Class<?> type = Class.forName("de.robv.android.xposed.XSharedPreferences");
            Object prefs = type.getConstructor(String.class, String.class)
                    .newInstance(BuildConfig.APPLICATION_ID, SETTINGS_FILE);
            try { type.getMethod("makeWorldReadable").invoke(prefs); } catch (Throwable ignored) { }
            Object result = type.getMethod("getAll").invoke(prefs);
            if (result instanceof java.util.Map) {
                @SuppressWarnings("unchecked") java.util.Map<String, ?> map = (java.util.Map<String, ?>) result;
                return map;
            }
        } catch (Throwable error) {
            Log.w(TAG, "legacy prefs unavailable", error);
        }
        return java.util.Collections.emptyMap();
    }

    private boolean installSafely(String packageName, String feature, HookInstall install) {
        try {
            install.run();
            return true;
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError || error instanceof ThreadDeath) throw (Error) error;
            HookDiagnostics.failure(packageName, feature, error);
            return false;
        }
    }

    @FunctionalInterface
    private interface HookInstall {
        void run() throws Throwable;
    }
}

