package com.aritxonly.myhypermodifier;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which widget providers currently sit on the launcher, read through the module's own inventory
 * bridge. Only used to order the settings lists, never to change what the hook installs.
 */
public final class DesktopWidgetPresence {
    private DesktopWidgetPresence() {}

    public static final class Snapshot {
        public final Set<String> components = new HashSet<>();
        public final Map<String, Integer> perPackage = new HashMap<>();
        public String error;

        public boolean onDesktop(String packageName, String className) {
            return components.contains(packageName + "/" + className);
        }

        public int count(String packageName) {
            Integer value = perPackage.get(packageName);
            return value == null ? 0 : value;
        }
    }

    /** Blocking for a short window; call off the main thread. */
    public static Snapshot request(Context context) {
        final Snapshot snapshot = new Snapshot();
        final Object lock = new Object();
        final boolean[] done = {false};
        Handler handler = new Handler(Looper.getMainLooper());
        ResultReceiver reply = new ResultReceiver(handler) {
            @Override protected void onReceiveResult(int code, Bundle result) {
                synchronized (lock) {
                    android.util.Log.i("MHM玻璃设置", "inventory reply code=" + code + " result=" + result);
                    if (result != null) {
                        if (code == 0) {
                            ArrayList<String> entries = result.getStringArrayList("widgets");
                            if (entries != null) for (String entry : entries) {
                                int tab = entry.indexOf('\t');
                                if (tab <= 0) continue;
                                String component = entry.substring(tab + 1).trim();
                                int slash = component.indexOf('/');
                                if (slash <= 0) continue;
                                String pkg = component.substring(0, slash);
                                snapshot.components.add(component);
                                Integer count = snapshot.perPackage.get(pkg);
                                snapshot.perPackage.put(pkg, count == null ? 1 : count + 1);
                            }
                        } else {
                            snapshot.error = result.getString("error", "无法读取桌面小组件");
                        }
                    }
                    done[0] = true;
                    lock.notifyAll();
                }
            }
        };
        Intent intent = new Intent(DesktopWidgetInventory.ACTION)
                .setPackage("com.android.systemui");
        intent.putExtra("reply", reply);
        intent.putExtra("sender", BuildConfig.APPLICATION_ID);
        try {
            context.sendBroadcast(intent);
            android.util.Log.i("MHM玻璃设置", "inventory request sent");
        } catch (Throwable error) {
            snapshot.error = error.getMessage();
            return snapshot;
        }
        synchronized (lock) {
            long deadline = System.currentTimeMillis() + 2500;
            while (!done[0]) {
                long wait = deadline - System.currentTimeMillis();
                if (wait <= 0) break;
                try { lock.wait(wait); } catch (InterruptedException interrupted) { break; }
            }
            if (!done[0] && snapshot.error == null) snapshot.error = "读取桌面小组件超时";
            android.util.Log.i("MHM玻璃设置", "inventory done=" + done[0] + " error=" + snapshot.error + " size=" + snapshot.components.size());
        }
        return snapshot;
    }

    static List<String> componentsOf(Snapshot snapshot) {
        return new ArrayList<>(snapshot.components);
    }
}






