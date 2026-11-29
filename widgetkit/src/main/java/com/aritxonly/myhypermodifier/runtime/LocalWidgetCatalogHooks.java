package com.aritxonly.myhypermodifier;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Process;
import android.os.Looper;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/** Extends the stock flat application list and native AppWidget details, never synthesizes cards. */
final class LocalWidgetCatalogHooks {
    static final String PACKAGE = "com.miui.personalassistant";
    private static final String ROOT = "com.miui.personalassistant.picker.";
    private static final String DETAIL = ROOT + "business.detail.bean.";
    private static final AtomicBoolean INSTALLED = new AtomicBoolean();
    static void install(XposedModule module, ClassLoader loader, SharedPreferences preferences) throws Throwable {
        if (Build.VERSION.SDK_INT < 36 || !INSTALLED.compareAndSet(false, true)) return;
        Binding binding = null;
        try {
            // Resolve the complete API/model contract before installing any Hook.
            binding = new Binding(module, loader, preferences);
            binding.install();
            HookDiagnostics.available(PACKAGE, "本地小组件目录");
        } catch (Throwable error) {
            if (binding != null) binding.rollback();
            INSTALLED.set(false);
            throw error;
        }
    }
    private static final class Binding {
        final XposedModule module;
        final SharedPreferences preferences;
        final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
        final AtomicInteger generation = new AtomicInteger();
        final AtomicBoolean failed = new AtomicBoolean();
        final AtomicBoolean deliveryReported = new AtomicBoolean();
        final Method prepareIcons, iconBody, convertApps, detailLoad, detailList, detailSuccess, listLoad, resume,
                intercepted, completion, continuationContext, contextElement, jobActive, parseMetadata, getTargetItem;
        final Class<?> homeRequest, baseContinuation, continuation, wrapperType, detailState, resultFailure;
        final Field requestPage, application, appPackage, appCount, appName, itemType, responseList, responseCode,
                detailCode, responseWidget, responsePackage, widgetProvider, itemProvider, itemComponent, itemUser, itemMiui,
                failureCause;
        final Field[] wrapperFields;
        final Constructor<?> appConstructor, detailConstructor, widgetConstructor, tipConstructor, failureConstructor;
        final Object suspended, jobKey;
        final LocalWidgetCatalogFlow detailFlow;
        final LocalWidgetCatalogModels localModels;
        final SharedPreferences.OnSharedPreferenceChangeListener preferenceListener;
        volatile boolean enabled;
        volatile WeakReference<Context> context = new WeakReference<>(null);
        volatile Snapshot snapshot;
        LocalWidgetCatalogSizes sizes;
        final AtomicReference<Object> viewer = new AtomicReference<>();
        final AtomicBoolean treeDumped = new AtomicBoolean();
        final AtomicBoolean entryMoved = new AtomicBoolean();
        volatile Object syntheticEntry;
        static final boolean DUMP_ONLY = true;

        private static android.view.View findEntryRow(android.view.View view, int depth, int[] budget) {
            if (view == null || depth > 20 || budget[0]-- <= 0) return null;
            if (!(view instanceof android.view.ViewGroup)) return null;
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); ++i) {
                android.view.View child = group.getChildAt(i);
                String text = textOf(child, 0);
                if (child.getVisibility() != android.view.View.VISIBLE) continue;
                if (text != null && text.contains("安卓小部件")) {
                    android.view.View deeper = findEntryRow(child, depth + 1, budget);
                    return deeper != null ? deeper : child;
                }
                android.view.View found = findEntryRow(child, depth + 1, budget);
                if (found != null) return found;
            }
            return null;
        }

        private static java.util.List<android.view.View> windowRoots() {
            java.util.List<android.view.View> out = new java.util.ArrayList<>();
            try {
                Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
                Object instance = manager.getMethod("getInstance").invoke(null);
                java.lang.reflect.Field views = manager.getDeclaredField("mViews");
                views.setAccessible(true);
                Object value = views.get(instance);
                if (value instanceof java.util.List) {
                    for (Object item : (java.util.List<?>) value) {
                        if (item instanceof android.view.View) out.add((android.view.View) item);
                    }
                }
            } catch (Throwable ignored) { }
            return out;
        }

        private static void collectTexts(android.view.View view, String needle, int depth, int[] budget, StringBuilder out) { if (view == null || depth > 30 || budget[0]-- <= 0) return; if (view instanceof android.widget.TextView) { CharSequence t = ((android.widget.TextView) view).getText(); if (t != null && t.toString().contains(needle)) out.append("HIT ").append(view.getWidth()).append("x").append(view.getHeight()).append(" vis=").append(view.getVisibility()).append(" shown=").append(view.isShown()).append(" @ ").append(pathOf(view)).append("~"); } if (view instanceof android.view.ViewGroup) { android.view.ViewGroup g = (android.view.ViewGroup) view; for (int i = 0; i < g.getChildCount(); ++i) collectTexts(g.getChildAt(i), needle, depth + 1, budget, out); } }

        private static android.view.View findText(android.view.View view, String needle, int depth, int[] budget) {
            if (view == null || depth > 30 || budget[0]-- <= 0) return null;
            if (view instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) view).getText();
                if (text != null && text.toString().contains(needle)) return view;
            }
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); ++i) {
                    android.view.View found = findText(group.getChildAt(i), needle, depth + 1, budget);
                    if (found != null) return found;
                }
            }
            return null;
        }

        private static String pathOf(android.view.View view) {
            StringBuilder out = new StringBuilder();
            android.view.View cursor = view;
            while (cursor != null) {
                android.view.ViewGroup parent = cursor.getParent() instanceof android.view.ViewGroup
                        ? (android.view.ViewGroup) cursor.getParent() : null;
                out.insert(0, cursor.getClass().getSimpleName()
                        + (parent == null ? " < " : ("[" + parent.indexOfChild(cursor) + "/" + parent.getChildCount() + "] < ")));
                cursor = parent;
            }
            return out.toString();
        }

        private java.util.List<Object> entryData(Object adapter) {
            java.util.List<Object> data = null;
            Class<?> owner = adapter.getClass();
            for (; owner != null && owner != Object.class; owner = owner.getSuperclass()) {
                for (java.lang.reflect.Field f : owner.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object value;
                    try { value = f.get(adapter); } catch (Throwable ignored) { continue; }
                    if (!(value instanceof java.util.List)) continue;
                    java.util.List<?> list = (java.util.List<?>) value;
                    if (list.isEmpty() || list.get(0) == null) continue;
                    if (list.get(0).getClass() != appName.getDeclaringClass()) continue;
                    @SuppressWarnings("unchecked") java.util.List<Object> cast = (java.util.List<Object>) list;
                    data = cast;
                }
            }
            return data;
        }

        private Drawable classicEntryIcon(Context app) {
            int id = app.getResources().getIdentifier("classic_widget_icon", "drawable", "com.miui.personalassistant");
            if (id == 0) id = 0x7f08014e;
            Drawable drawable = null;
            try { drawable = app.getDrawable(id); } catch (Throwable ignored) { }
            if (drawable != null) return drawable;
            try { return app.getPackageManager().getApplicationIcon("com.miui.personalassistant"); } catch (Throwable ignored) { return null; }
        }

        private boolean syncEntryTop(android.view.View rvView) {
            try {
                Object adapter = rvView.getClass().getMethod("getAdapter").invoke(rvView);
                return adapter != null && fixEntryList(adapter, true);
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "入口置顶", error);
                return false;
            }
        }

        private boolean holds(java.util.List<Object> data, Object item) {
            for (Object row : data) if (row == item) return true;
            return false;
        }

        private boolean fixEntryList(Object adapter, boolean notify) {
            try {
                java.util.List<Object> data = entryData(adapter);
                if (data == null) return false;
                boolean changed = false;
                int real = -1;
                for (int i = 0; i < data.size(); ++i) {
                    Object row = data.get(i);
                    if (row != null && row != syntheticEntry && "classic_widget_entry".equals(appPackage.get(row))) { real = i; break; }
                }
                if (real > 0) {
                    if (data.get(0) == syntheticEntry) data.remove(0);
                    int index = -1;
                    for (int i = 0; i < data.size(); ++i) {
                        Object row = data.get(i);
                        if (row != null && row != syntheticEntry && "classic_widget_entry".equals(appPackage.get(row))) { index = i; break; }
                    }
                    if (index > 0) data.add(0, data.remove(index));
                    changed = true;
                } else if (real == 0) {
                    if (syntheticEntry != null && holds(data, syntheticEntry)) { data.remove(syntheticEntry); changed = true; }
                } else if (syntheticEntry == null || !holds(data, syntheticEntry)) {
                    if (syntheticEntry == null) {
                        Context app = context.get();
                        if (app == null) return false;
                        syntheticEntry = appConstructor.newInstance("app", "classic_widget_entry", "安卓小部件", 0, "", "",
                                0, "安卓小部件", classicEntryIcon(app), 0);
                    }
                    data.add(0, syntheticEntry);
                    changed = true;
                }
                if (changed) {
                    android.util.Log.i("MyHyperModifier", "entry head ensured size=" + data.size() + " notify=" + notify);
                    if (notify) adapter.getClass().getMethod("notifyDataSetChanged").invoke(adapter);
                }
                return true;
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "入口置顶", error);
                return false;
            }
        }

        private boolean promoteDataEntry(android.view.View rvView) {
            try {
                Object adapter = rvView.getClass().getMethod("getAdapter").invoke(rvView);
                if (adapter == null) return false;
                java.util.List<Object> data = null;
                Class<?> owner = adapter.getClass();
                for (; owner != null && owner != Object.class; owner = owner.getSuperclass()) {
                    for (java.lang.reflect.Field f : owner.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                        f.setAccessible(true);
                        Object value = f.get(adapter);
                        if (!(value instanceof java.util.List)) continue;
                        java.util.List<?> list = (java.util.List<?>) value;
                        if (list.isEmpty() || list.get(0) == null) continue;
                        if (list.get(0).getClass() != appName.getDeclaringClass()) continue;
                        @SuppressWarnings("unchecked") java.util.List<Object> cast = (java.util.List<Object>) list;
                        data = cast;
                    }
                }
                if (data == null) {
                    android.util.Log.i("MyHyperModifier", "entry data list not found");
                    return false;
                }
                int at = -1;
                for (int i = 0; i < data.size(); ++i) {
                    Object row = data.get(i);
                    if (row != null && "classic_widget_entry".equals(appPackage.get(row))) { at = i; break; }
                }
                if (at < 0) {
                    android.util.Log.i("MyHyperModifier", "entry not in data yet size=" + data.size());
                    return false;
                }
                if (at == 0) {
                    android.util.Log.i("MyHyperModifier", "entry already head");
                    return true;
                }
                data.add(0, data.remove(at));
                adapter.getClass().getMethod("notifyDataSetChanged").invoke(adapter);
                android.util.Log.i("MyHyperModifier", "entry moved to data head from " + at + " size=" + data.size());
                return true;
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "入口置顶", error);
                return false;
            }
        }

        private boolean buildEntryHeader(android.view.View rvView) {
            try {
                Object adapter = rvView.getClass().getMethod("getAdapter").invoke(rvView);
                if (adapter == null) return false;
                Class<?> owner = adapter.getClass();
                int def = (int) owner.getMethod("getDefItemCount").invoke(adapter);
                android.view.ViewGroup header = (android.view.ViewGroup) owner.getMethod("getHeaderLayout").invoke(adapter);
                if (header != null) for (int i = 0; i < header.getChildCount(); ++i) {
                    if (containsText(header.getChildAt(i), "安卓小部件", 0)) {
                        android.util.Log.i("MyHyperModifier", "entry already header");
                        return true;
                    }
                }
                int type = (int) owner.getMethod("getItemViewType", int.class).invoke(adapter, def);
                Method create = null, bind = null;
                for (Method m : owner.getMethods()) {
                    if (m.getName().equals("createViewHolder") && m.getParameterCount() == 2) create = m;
                    if (m.getName().equals("bindViewHolder") && m.getParameterCount() == 2) bind = m;
                }
                if (create == null || bind == null) {
                    android.util.Log.i("MyHyperModifier", "no create/bind on " + owner.getSimpleName());
                    return false;
                }
                Object holder = create.invoke(adapter, rvView, type);
                bind.invoke(adapter, holder, def);
                Object itemView = holder.getClass().getField("itemView").get(holder);
                boolean ready = hasVisibleText((android.view.View) itemView, "安卓小部件");
                android.util.Log.i("MyHyperModifier", "entry holder built type=" + type + " view=" + itemView.getClass().getSimpleName()
                        + " ready=" + ready + " text=" + textOf((android.view.View) itemView, 0));
                if (!ready) return false;
                android.view.View entryRow = (android.view.View) itemView;
                android.view.ViewGroup host = ((android.view.View) rvView).getParent() instanceof android.view.ViewGroup
                        ? (android.view.ViewGroup) ((android.view.View) rvView).getParent() : null;
                if (host == null) return false;
                android.view.ViewGroup slot = host.getParent() instanceof android.view.ViewGroup
                        ? (android.view.ViewGroup) host.getParent() : null;
                if (!(slot instanceof android.widget.LinearLayout)) {
                    android.util.Log.i("MyHyperModifier", "slot is " + (slot == null ? "null" : slot.getClass().getSimpleName()));
                    slot = host;
                }
                int rowHeight = 0;
                android.view.ViewGroup rows = (android.view.ViewGroup) rvView;
                for (int i = 0; i < rows.getChildCount(); ++i) {
                    int h = rows.getChildAt(i).getHeight();
                    if (h > 0) { rowHeight = h; break; }
                }
                if (rowHeight <= 0) rowHeight = 229;
                entryRow.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, rowHeight));
                slot.addView(entryRow, 0);
                android.util.Log.i("MyHyperModifier", "entry row inserted at 0 of " + slot.getClass().getSimpleName()
                        + " rows=" + rowHeight + " slotChildren=" + slot.getChildCount());
                return true;
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "入口置顶", error);
                return false;
            }
        }

        private void inspectRowPositions(android.view.View rvView) {
            try {
                android.view.ViewGroup rows = (android.view.ViewGroup) rvView;
                StringBuilder out = new StringBuilder("positions ");
                Object adapter = rvView.getClass().getMethod("getAdapter").invoke(rvView);
                for (int i = 0; i < rows.getChildCount(); ++i) {
                    android.view.View child = rows.getChildAt(i);
                    Object holder = rvView.getClass().getMethod("getChildViewHolder", android.view.View.class).invoke(rvView, child);
                    int pos = (int) holder.getClass().getMethod("getAbsoluteAdapterPosition").invoke(holder);
                    int type = (int) holder.getClass().getMethod("getItemViewType").invoke(holder);
                    String name = textOf(child, 0);
                    out.append('[').append(pos).append('/').append(type).append(':').append(name).append(']');
                }
                android.util.Log.i("MyHyperModifier", out.length() > 1200 ? out.substring(0, 1200) : out.toString());
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "行位置", error);
            }
        }

        private void inspectAdapter(Object adapter) {
            try {
                int count = (int) adapter.getClass().getMethod("getItemCount").invoke(adapter);
                StringBuilder out = new StringBuilder("inspect " + adapter.getClass().getSimpleName() + " count=" + count);
                for (String name : new String[]{"getDefItemCount", "getHeaderLayoutCount", "getFooterLayoutCount", "hasHeaderLayout", "hasFooterLayout"}) {
                    try { out.append(' ').append(name).append('=').append(adapter.getClass().getMethod(name).invoke(adapter)); }
                    catch (Throwable ignored) { }
                }
                out.append(" | ");
                Class<?> owner = adapter.getClass();
                for (; owner != null && owner != Object.class; owner = owner.getSuperclass()) {
                    for (java.lang.reflect.Field f : owner.getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                        f.setAccessible(true);
                        Object value = f.get(adapter);
                        if (!(value instanceof java.util.List)) continue;
                        java.util.List<?> list = (java.util.List<?>) value;
                        out.append(f.getName()).append('=').append(list.size()).append('{');
                        for (int i : new int[]{0, list.size() - 2, list.size() - 1}) {
                            if (i < 0 || i >= list.size()) continue;
                            Object item = list.get(i);
                            out.append(i).append(':').append(item == null ? "null" : item.getClass().getSimpleName());
                            if (item != null) {
                                try { out.append('/').append(appName.get(item)); } catch (Throwable ignored) { }
                                try { out.append('/').append(appPackage.get(item)); } catch (Throwable ignored) { }
                            }
                            out.append(' ');
                        }
                        out.append("} ");
                    }
                }
                android.util.Log.i("MyHyperModifier", out.length() > 1200 ? out.substring(0, 1200) : out.toString());
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "适配器检查", error);
            }
        }

        private static boolean hasVisibleText(android.view.View view, String needle) {
            if (view == null) return false;
            if (view instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) view).getText();
                if (text != null && text.toString().contains(needle) && view.getVisibility() == android.view.View.VISIBLE) return true;
            }
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); ++i) if (hasVisibleText(group.getChildAt(i), needle)) return true;
            }
            return false;
        }

        private void promoteFooter(Object adapter, Object footer, Method dropFooter, Method addHeaderView, String source) {
            try {
                if (!(footer instanceof android.view.View)) {
                    android.util.Log.i("MyHyperModifier", source + " arg not a view: " + footer);
                    return;
                }
                android.view.View view = (android.view.View) footer;
                android.util.Log.i("MyHyperModifier", source + " view=" + view.getClass().getSimpleName()
                        + " containsEntry=" + containsText(view, "安卓小部件", 0));
                dropFooter.invoke(adapter, view);
                addHeaderView.invoke(adapter, view);
                entryMoved.set(true);
                android.util.Log.i("MyHyperModifier", source + " promoted to header");
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "入口置顶", error);
            }
        }

        private static boolean containsText(android.view.View view, String needle, int depth) {
            if (view == null || depth > 3) return false;
            if (view instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) view).getText();
                if (text != null && text.toString().contains(needle)) return true;
            }
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); ++i) if (containsText(group.getChildAt(i), needle, depth + 1)) return true;
            }
            return false;
        }

        private boolean moveEntryToHeader(android.view.View rvView) {
            try {
                android.util.Log.i("MyHyperModifier", "move start on " + rvView.getClass().getName());
                Object adapter = rvView.getClass().getMethod("getAdapter").invoke(rvView);
                android.util.Log.i("MyHyperModifier", "adapter=" + (adapter == null ? "null" : adapter.getClass().getSimpleName()));
                if (adapter == null) return false;
                Class<?> owner = adapter.getClass();
                android.view.ViewGroup header = (android.view.ViewGroup) owner.getMethod("getHeaderLayout").invoke(adapter);
                if (header != null) for (int i = 0; i < header.getChildCount(); ++i) {
                    if (containsText(header.getChildAt(i), "安卓小部件", 0)) {
                        android.util.Log.i("MyHyperModifier", "entry already in header");
                        return true;
                    }
                }
                android.view.ViewGroup footer = (android.view.ViewGroup) owner.getMethod("getFooterLayout").invoke(adapter);
                android.view.View entry = null;
                if (footer != null) for (int i = 0; i < footer.getChildCount(); ++i) {
                    android.view.View child = footer.getChildAt(i);
                    if (containsText(child, "安卓小部件", 0)) { entry = child; break; }
                }
                if (entry == null) for (int i = 0; i < ((android.view.ViewGroup) rvView).getChildCount(); ++i) {
                    android.view.View child = ((android.view.ViewGroup) rvView).getChildAt(i);
                    if (containsText(child, "安卓小部件", 0)) { entry = child; break; }
                }
                if (entry == null) {
                    android.util.Log.i("MyHyperModifier", "entry view not located (footer=" + (footer == null ? -1 : footer.getChildCount()) + ")");
                    return false;
                }
                java.lang.reflect.Method removeFooter = owner.getMethod("removeFooterView", android.view.View.class);
                java.lang.reflect.Method addHeader = owner.getMethod("addHeaderView", android.view.View.class);
                android.util.Log.i("MyHyperModifier", "moving entry " + entry.getClass().getSimpleName() + " footer->header, size="
                        + entry.getWidth() + "x" + entry.getHeight());
                if (entry.getParent() instanceof android.view.ViewGroup) removeFooter.invoke(adapter, entry);
                addHeader.invoke(adapter, entry);
                android.util.Log.i("MyHyperModifier", "entry now header, header children="
                        + (owner.getMethod("getHeaderLayout").invoke(adapter) == null ? -1
                        : ((android.view.ViewGroup) owner.getMethod("getHeaderLayout").invoke(adapter)).getChildCount()));
                return true;
            } catch (Throwable error) {
                HookDiagnostics.failure(PACKAGE, "入口置顶", error);
                return false;
            }
        }

        private boolean moveEntryTop(android.view.View rvView) {
            android.view.View root = rvView.getRootView();
            android.view.View row = findEntryRow((android.view.ViewGroup) root, 0, new int[] {4000});
            if (row == null) {
                android.util.Log.i("MyHyperModifier", "entry row not found by dfs");
                return false;
            }
            android.view.ViewGroup parent = row.getParent() instanceof android.view.ViewGroup
                    ? (android.view.ViewGroup) row.getParent() : null;
            if (parent == null) return false;
            while (parent != null && parent.getChildCount() == 1
                    && !parent.getClass().getName().endsWith("RecyclerView")) {
                row = parent;
                parent = row.getParent() instanceof android.view.ViewGroup ? (android.view.ViewGroup) row.getParent() : null;
            }
            if (parent == null) return false;
            android.util.Log.i("MyHyperModifier", "entry row=" + row.getClass().getSimpleName() + " parent="
                    + parent.getClass().getSimpleName() + " children=" + parent.getChildCount() + " index=" + parent.indexOfChild(row));
            if (parent.getChildAt(0) == row) {
                android.util.Log.i("MyHyperModifier", "entry already first");
                return true;
            }
            if (parent instanceof android.widget.LinearLayout) {
                int index = parent.indexOfChild(row);
                parent.removeView(row);
                ((android.widget.LinearLayout) parent).addView(row, 0);
                android.util.Log.i("MyHyperModifier", "entry moved to index 0 (was " + index + ")");
                return true;
            }
            return false;
        }

        private static String textOf(android.view.View view, int depth) {
            if (view instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) view).getText();
                if (text != null && text.length() > 0) return text.length() > 16 ? text.subSequence(0, 16).toString() : text.toString();
            }
            if (depth < 2 && view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); ++i) {
                    String text = textOf(group.getChildAt(i), depth + 1);
                    if (text != null) return text;
                }
            }
            return null;
        }

        private static void dumpTree(android.view.View view, int depth, StringBuilder out, int[] budget) {
            if (view == null || budget[0]-- <= 0 || depth > 30) return;
            for (int i = 0; i < depth; ++i) out.append("  ");
            out.append(view.getClass().getSimpleName());
            int id = view.getId();
            if (id != 0) {
                try { out.append('#').append(view.getResources().getResourceEntryName(id)); }
                catch (Throwable ignored) { out.append('#').append(Integer.toHexString(id)); }
            }
            out.append(' ').append(view.getWidth()).append('x').append(view.getHeight());
            if (view.getVisibility() != android.view.View.VISIBLE) out.append(" vis=").append(view.getVisibility());
            if (view instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) view).getText();
                if (text != null && text.length() > 0) out.append(" text=").append(text.length() > 24 ? text.subSequence(0, 24) + "…" : text);
            }
            out.append('\n');
            if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); ++i) dumpTree(group.getChildAt(i), depth + 1, out, budget);
            }
        }
        boolean registered;
        final List<XposedInterface.HookHandle> handles = new ArrayList<>();
        boolean listening;
        final ClassLoader loader;

        Binding(XposedModule module, ClassLoader loader, SharedPreferences preferences) throws Throwable {
            this.module = module; this.preferences = preferences; this.loader = loader;
            Class<?> repo = type(loader, ROOT + "business.detail.PickerDetailRepository");
            detailLoad = exactMethod(repo, "getPickerData", 10);
            detailState = type(loader, ROOT + "business.detail.PickerDetailRepository$getPickerData$1");
            continuation = detailLoad.getParameterTypes()[9];
            detailFlow = new LocalWidgetCatalogFlow(
                    type(loader, String.join(".", "kotlinx", "coroutines", "flow", "q")),
                    type(loader, String.join(".", "kotlinx", "coroutines", "flow", "d")),
                    type(loader, String.join(".", "kotlinx", "coroutines", "flow", "e")), continuation);
            resume = continuation.getMethod("resumeWith", Object.class);
            continuationContext = continuation.getMethod("getContext");
            baseContinuation = type(loader, String.join(".", "kotlin", "coroutines", "jvm", "internal", "BaseContinuationImpl"));
            completion = baseContinuation.getMethod("getCompletion");
            intercepted = type(loader, String.join(".", "kotlin", "coroutines", "jvm", "internal", "ContinuationImpl"))
                    .getMethod("intercepted");
            LocalWidgetCatalogJob job = new LocalWidgetCatalogJob(continuationContext.getReturnType(),
                    type(loader, String.join(".", "kotlinx", "coroutines", "JobCancellationException"))
                            .getField("job").getType());
            jobKey = job.key;
            contextElement = job.contextGet;
            jobActive = job.active;
            suspended = type(loader, String.join(".", "kotlin", "coroutines", "intrinsics", "CoroutineSingletons"))
                    .getField("COROUTINE_SUSPENDED").get(null);
            resultFailure = type(loader, String.join(".", "kotlin", "Result$Failure"));
            failureCause = field(resultFailure, "exception");
            failureConstructor = resultFailure.getConstructor(Throwable.class);
            Class<?> listRepo = type(loader, ROOT + "business.list.viewmodel.PickerAppListRepository");
            listLoad = listRepo.getDeclaredMethod("loadDataFromService", int.class, int.class, continuation);
            prepareIcons = type(loader, ROOT + "business.list.viewmodel.PickerAppListRepositoryKt")
                    .getDeclaredMethod("traversalAppListDataSetLocalIcon", List.class, continuation);
            iconBody = type(loader, ROOT + "business.list.viewmodel.PickerAppListRepositoryKt$traversalAppListDataSetLocalIcon$2")
                    .getDeclaredMethod("invokeSuspend", Object.class);
            Class<?> home = type(loader, ROOT + "business.home.viewmodel.PickerMainViewModel");
            convertApps = home.getDeclaredMethod("convertAppListToCards", List.class);
            homeRequest = type(loader, ROOT + "business.home.viewmodel.PickerMainViewModel$loadAppList$1");
            requestPage = field(homeRequest, "$requestPage");
            application = field(type(loader, "com.miui.personalassistant.PAApplication"), "f");
            Class<?> app = type(loader, ROOT + "business.list.bean.PickerListAppData");
            appConstructor = app.getConstructor(String.class, String.class, String.class, int.class,
                    String.class, String.class, int.class, String.class, Drawable.class, int.class);
            appPackage = field(app, "appPackage"); appCount = field(app, "appWidgetAmount");
            appName = field(app, "appName"); itemType = field(app, "itemType");
            Class<?> detail = type(loader, DETAIL + "PickerDetailResponse");
            Class<?> widget = type(loader, DETAIL + "PickerDetailResponseWidget");
            Class<?> tip = type(loader, DETAIL + "PickerDetailTipStr");
            widgetConstructor = widget.getConstructor(String.class, String.class, String.class,
                    String.class, String.class, int.class, int.class, int.class, List.class,
                    int.class, boolean.class, android.os.Bundle.class);
            tipConstructor = tip.getConstructor(String.class, String.class);
            detailConstructor = detail.getConstructor(String.class, String.class, int.class,
                    int.class, int.class, String.class, String.class, String.class, String.class,
                    int.class, String.class, String.class, String.class, String.class, String.class,
                    tip, type(loader, DETAIL + "PickerDetailSupperAppInfo"), widget,
                    type(loader, DETAIL + "PickerDetailResponseMaml"), Long.class,
                    type(loader, "miui.drm.DrmManager$DrmResult"));
            wrapperType = type(loader, DETAIL + "PickerDetailResponseWrapper");
            Class<?> viewModel = type(loader, ROOT + "business.detail.PickerDetailViewModel");
            detailList = viewModel.getDeclaredMethod("getPickerDetailList", android.os.Bundle.class);
            detailSuccess = viewModel.getDeclaredMethod("requestPickerDetailDataSuccess", wrapperType, boolean.class);
            detailSuccess.setAccessible(true);
            localModels = new LocalWidgetCatalogModels(wrapperType, detail, tip);
            responseList = field(wrapperType, "pickerDetailResponses"); responseCode = field(wrapperType, "responseCode");
            wrapperFields = wrapperType.getDeclaredFields();
            for (Field f : wrapperFields) if (!Modifier.isStatic(f.getModifiers())) f.setAccessible(true);
            detailCode = field(detail, "implUniqueCode"); responseWidget = field(detail, "widgetImplInfo");
            responsePackage = field(detail, "appPackage"); widgetProvider = field(widget, "widgetProviderName");
            getTargetItem = type(loader, ROOT + "business.detail.utils.PickerDetailUtil")
                    .getDeclaredMethod("getAddTargetItemInfo", detail);
            Class<?> item = type(loader, "com.miui.personalassistant.widget.iteminfo.AppWidgetItemInfo");
            parseMetadata = item.getDeclaredMethod("parseWidgetMetaData");
            itemProvider = field(item, "providerInfo"); itemComponent = field(item, "provider");
            itemUser = item.getField("user"); itemMiui = item.getField("isMIUIWidget");
            // Validate metadata once; compatible releases are accepted regardless of versionCode.
            requireType(requestPage, int.class); requireType(application, Context.class);
            requireType(appPackage, String.class); requireType(appCount, int.class);
            requireType(responseList, List.class); requireType(responseCode, int.class);
            requireType(detailCode, String.class); requireType(responsePackage, String.class);
            requireType(widgetProvider, String.class); requireType(itemMiui, boolean.class);
            requireType(itemComponent, android.content.ComponentName.class);
            requireType(itemUser, android.os.UserHandle.class);
            convertApps.setAccessible(true);
            preferenceListener = (prefs, name) -> {
                if (name == null || "module_hooks_enabled".equals(name) || "widgetkit_enabled".equals(name) || "widgetkit_catalog_enabled".equals(name)) readEnabled();
            };
        }

        void install() {
            installPinRouting();
            handles.add(module.hook(prepareIcons).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (!enabled || failed.get()) return chain.proceed();
                if (!enabled || failed.get()) return chain.proceed();
                int page = homePage(chain.getArg(1));
                if (page < 0) return chain.proceed();
                // Preserve raw cloud size/end-of-page semantics; expanded rows are consumed only
                // by the stock flat-card converter, after the paging decision has already run.
                LocalWidgetCatalogPage rows = new LocalWidgetCatalogPage((List<?>) chain.getArg(0), page == 0, generation.get());
                android.util.Log.i("MyHyperModifier", "dbg prepareIcons page=" + page + " remote=" + rows.size());
                if (page == 0 && !rows.isEmpty()) {
                    android.util.Log.i("MyHyperModifier", "dbg row0 " + rows.get(0));
                    android.util.Log.i("MyHyperModifier", "dbg rowLast " + rows.get(rows.size() - 1));
                    for (int i = 0; i < rows.size(); ++i) {
                        Object row = rows.get(i);
                        android.util.Log.i("MyHyperModifier", "dbg r" + i + " pkg=" + appPackage.get(row)
                                + " type=" + itemType.get(row) + " name=" + appName.get(row));
                    }
                }
                return chain.proceed(new Object[]{rows, chain.getArg(1)});
            }));
            handles.add(module.hook(iconBody).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                if (result instanceof LocalWidgetCatalogPage && enabled && !failed.get()
                        && Looper.myLooper() != Looper.getMainLooper()) {
                    LocalWidgetCatalogPage rows = (LocalWidgetCatalogPage) result;
                    if (rows.epoch == generation.get()) {
                        try {
                            expandRows(rows);
                            android.util.Log.i("MyHyperModifier", "dbg expand first=" + rows.first
                                    + " remote=" + rows.size() + " expanded=" + (rows.expanded == null ? -1 : rows.expanded.size()));
                        } catch (Throwable error) { fail(error); }
                    }
                }
                return result;
            }));
            handles.add(module.hook(convertApps).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object input = chain.getArg(0);
                if (input instanceof LocalWidgetCatalogPage) {
                    LocalWidgetCatalogPage rows = (LocalWidgetCatalogPage) input;
                    if (enabled && rows.epoch == generation.get() && rows.expanded != null) {
                        Object result = chain.proceed(new Object[]{rows.expanded});
                        android.util.Log.i("MyHyperModifier", "dbg convert in=" + rows.expanded.size()
                                + " out=" + (result instanceof java.util.List ? ((java.util.List<?>) result).size() : -1));
                        if (result instanceof java.util.List) {
                            java.util.List<?> out = (java.util.List<?>) result;
                            for (int i : new int[]{0, 1, 33, 40, 57}) {
                                if (i >= out.size()) continue;
                                Object it = out.get(i);
                                StringBuilder sb = new StringBuilder("dbg card" + i + " " + (it == null ? "null" : it.getClass().getName()) + " {");
                                if (it != null) for (java.lang.reflect.Field f : it.getClass().getDeclaredFields()) {
                                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                                    try { f.setAccessible(true); sb.append(f.getName()).append('=').append(f.get(it)).append(' '); }
                                    catch (Throwable ignored) { }
                                }
                                android.util.Log.i("MyHyperModifier", sb.append('}').toString());
                            }
                        }
                        Snapshot local = snapshot;
                        if (rows.first && local != null && !local.apps.isEmpty()
                                && deliveryReported.compareAndSet(false, true)) {
                            android.util.Log.i("MyHyperModifier", "Local widget catalogue delivered: rows=" + rows.expanded.size());
                            HookDiagnostics.observed(PACKAGE, "本地小组件目录已交付", "已交付原生转换器；rows=" + rows.expanded.size());
                        }
                        return result;
                    }
                }
                return chain.proceed();
            }));
            // Cloud failure can occur before the stock background icon stage. Only the home
            // request gets a local fallback; cancellation and other list screens stay stock.
            handles.add(module.hook(listLoad).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object target = chain.getArg(2);
                if (!enabled || failed.get() || !homeRequest.isInstance(target)) return chain.proceed();
                boolean first = (int) chain.getArg(0) == 0;
                int epoch = generation.get();
                Object proxy = Proxy.newProxyInstance(continuation.getClassLoader(), new Class<?>[]{continuation}, new ForwardingContinuation(target, (self, method, args) -> {
                    if (!"resumeWith".equals(method.getName())) return invoke(method, target, args);
                    Object value = args[0];
                    if (!resultFailure.isInstance(value) || cancelled(value)) {
                        if (!resultFailure.isInstance(value)) {
                            StringBuilder sb = new StringBuilder("dbg wrap " + value.getClass().getName() + " {");
                            for (java.lang.reflect.Field f : value.getClass().getDeclaredFields()) {
                                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                                try {
                                    f.setAccessible(true);
                                    Object v = f.get(value);
                                    sb.append(f.getName()).append('=').append(v instanceof java.util.List ? ("list[" + ((java.util.List<?>) v).size() + "]") : v).append(' ');
                                } catch (Throwable ignored) { }
                            }
                            android.util.Log.i("MyHyperModifier", sb.append('}').toString());
                        }
                        return invoke(resume, target, args);
                    }
                    worker.execute(() -> {
                        Object result = value;
                        try {
                            LocalWidgetCatalogPage rows = new LocalWidgetCatalogPage(Collections.emptyList(), first, epoch);
                            expandRows(rows);
                            if (!rows.isEmpty()) result = rows;
                        } catch (Throwable error) { fail(error); }
                        deliver(target, enabled && epoch == generation.get() ? result : value);
                    });
                    return null;
                }));
                return chain.proceed(new Object[]{chain.getArg(0), chain.getArg(1), proxy});
            }));
            handles.add(module.hook(detailLoad).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Snapshot data = snapshot;
                if (enabled && !failed.get() && data == null) {
                    try { data = load(); } catch (Throwable ignored) { }
                }
                String pkg = (String) chain.getArg(1);
                if (pkg == null || pkg.isEmpty()) return chain.proceed();
                // Only application overviews: never replace an individual paid/MAML product.
                if (!enabled || failed.get() || !empty(chain.getArg(4))
                        || !empty(chain.getArg(5)) || !empty(chain.getArg(7))) return chain.proceed();
                Object target = chain.getArg(9);
                int epoch = generation.get();
                AtomicBoolean delivered = new AtomicBoolean();
                Object proxy = Proxy.newProxyInstance(continuation.getClassLoader(), new Class<?>[]{continuation}, new ForwardingContinuation(target, (self, method, args) -> {
                    if (!"resumeWith".equals(method.getName())) return invoke(method, target, args);
                    if (!detailFlow.supports(args[0])) return invoke(method, target, args);
                    mergeAndDeliver(pkg, target, args[0], epoch, delivered);
                    return null;
                }));
                Object[] args = new Object[10];
                for (int i = 0; i < args.length; ++i) args[i] = chain.getArg(i);
                args[9] = proxy;
                Object result = chain.proceed(args);
                if (result == suspended) return result;
                if (!detailFlow.supports(result)) return result;
                mergeAndDeliver(pkg, target, result, epoch, delivered);
                return suspended;
            }));
            handles.add(module.hook(detailList).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (!enabled || failed.get()) return chain.proceed();
                android.os.Bundle bundle = (android.os.Bundle) chain.getArg(0);
                if (bundle == null) return chain.proceed();
                String type = bundle.getString("type");
                int kind;
                try { kind = type == null ? 3 : Integer.parseInt(type); }
                catch (NumberFormatException bad) { return chain.proceed(); }
                String pkg = bundle.getString("appPackage");
                if (kind != 3 || pkg == null || pkg.isEmpty() || certifiedPackage(pkg)) return chain.proceed();
                Object local = details(pkg);
                List<Object> rows = (List<Object>) responseList.get(local);
                android.util.Log.i("MyHyperModifier", "pin detail local rows=" + rows.size() + " pkg=" + pkg);
                if (rows.isEmpty()) return chain.proceed();
                detailSuccess.invoke(chain.getThisObject(), local, true);
                return null;
            }));
            handles.add(module.hook(parseMetadata).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                if (enabled) {
                    Snapshot data = snapshot;
                    Object component = itemComponent.get(chain.getThisObject());
                    if (data != null && component instanceof android.content.ComponentName
                            && data.providers.containsKey(((android.content.ComponentName) component).flattenToString()))
                        itemMiui.setBoolean(chain.getThisObject(), true);
                }
                return result;
            }));
            handles.add(module.hook(getTargetItem).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object source = chain.getArg(0);
                if (!enabled || !LocalWidgetCatalogPolicy.local((String) detailCode.get(source))) return chain.proceed();
                Object result = chain.proceed();
                Snapshot data = snapshot;
                AppWidgetProviderInfo info = data == null ? null : data.providers.get(
                        ((String) detailCode.get(source)).substring(LocalWidgetCatalogPolicy.PREFIX.length()));
                if (result != null && info != null && itemProvider.getDeclaringClass().isInstance(result)) {
                    itemProvider.set(result, info); itemUser.set(result, info.getProfile()); itemMiui.setBoolean(result, true);
                }
                return result;
            }));
            preferences.registerOnSharedPreferenceChangeListener(preferenceListener);
            listening = true;
            readEnabled();
            try {
                final Method submitList = type(homeRequest.getClassLoader(), "androidx.recyclerview.widget.ListAdapter")
                        .getDeclaredMethod("submitList", List.class);
                handles.add(module.hook(submitList).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object in = chain.getArg(0);
                    android.util.Log.i("MyHyperModifier", "dbg submitList "
                            + chain.getThisObject().getClass().getName() + " size="
                            + (in instanceof List ? ((List<?>) in).size() : -1));
                    return chain.proceed();
                }));
            } catch (Throwable missing) {
                android.util.Log.i("MyHyperModifier", "dbg no ListAdapter");
            }
            try {
                Class<?> paging = Class.forName("com.miui.personalassistant.picker.core.bean.PagingResult", false, homeRequest.getClassLoader());
                final Class<?> card = Class.forName("com.miui.personalassistant.picker.core.bean.Card", false, homeRequest.getClassLoader());
                final java.lang.reflect.Field typeField = card.getDeclaredField("cardType");
                final java.lang.reflect.Field uuidField = card.getDeclaredField("cardUuid");
                typeField.setAccessible(true); uuidField.setAccessible(true);
                for (final Method success : paging.getMethods()) {
                    if (!success.getName().equals("setPageIn")) continue;
                    final int argCount = success.getParameterCount();
                    handles.add(module.hook(success).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        StringBuilder sb = new StringBuilder("setPageIn args=");
                        for (int i = 0; i < argCount; ++i) sb.append(chain.getArg(i)).append(' ');
                        android.util.Log.i("MyHyperModifier", sb.toString());
                        return chain.proceed();
                    }));
                }
                Method classic = null;
                try {
                    for (Method m : Class.forName("com.miui.personalassistant.picker.util.h", false, homeRequest.getClassLoader()).getDeclaredMethods()) {
                        if (m.getName().equals("a") && m.getParameterCount() == 1
                                && m.getParameterTypes()[0] == android.app.Application.class) { classic = m; break; }
                    }
                } catch (Throwable ignored) { }
                final Method classicFactory = classic;
                for (final Method success : paging.getDeclaredMethods()) {
                    if (!success.getName().equals("createSuccess")) continue;
                    final int argCount = success.getParameterCount();
                    handles.add(module.hook(success).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object payload = null;
                        for (int i = 0; i < argCount; ++i) {
                            if (chain.getArg(i) instanceof List) payload = chain.getArg(i);
                        }
                        if (enabled && !failed.get() && classicFactory != null && payload instanceof List) {
                            try {
                                @SuppressWarnings("unchecked") List<Object> rows = (List<Object>) payload;
                                if (rows.size() > 20 && typeField.getInt(rows.get(1)) == 20) {
                                    Object entry = classicFactory.invoke(null, application.get(null));
                                    if (card.isInstance(entry)) {
                                        rows.add(1, entry);
                                        android.util.Log.i("MyHyperModifier", "classic entry injected at top: type="
                                                + typeField.getInt(entry) + " uuid=" + uuidField.get(entry) + " total=" + rows.size());
                                    }
                                }
                            } catch (Throwable error) { HookDiagnostics.failure(PACKAGE, "提升安卓入口", error); }
                        }
                        Object created = chain.proceed();
                        if (enabled && created != null && paging.isInstance(created)) {
                            StringBuilder sb = new StringBuilder("paging=" + created.getClass().getSimpleName() + "{");
                            for (java.lang.reflect.Field f : paging.getDeclaredFields()) {
                                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                                try { f.setAccessible(true); sb.append(f.getName()).append('=').append(f.get(created)).append(' '); }
                                catch (Throwable ignored) { }
                            }
                            android.util.Log.i("MyHyperModifier", sb.append('}').toString());
                        }
                        return created;
                    }));
                }
            } catch (Throwable missing) {
                android.util.Log.i("MyHyperModifier", "dbg no PagingResult " + missing);
            }
            try {
                final Class<?> quick = Class.forName("com.chad.library.adapter.base.BaseQuickAdapter", false, homeRequest.getClassLoader());
                final Method setFooter = quick.getMethod("setFooterView", android.view.View.class);
                final Method addFooter = quick.getMethod("addFooterView", android.view.View.class);
                final Method dropFooter = quick.getMethod("removeFooterView", android.view.View.class);
                final Method addHeaderView = quick.getMethod("addHeaderView", android.view.View.class);
                XposedInterface.HookHandle footer = module.hook(setFooter).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (enabled) promoteFooter(chain.getThisObject(), chain.getArg(0), dropFooter, addHeaderView, "setFooter");
                    return result;
                });
                handles.add(footer);
                handles.add(module.hook(addFooter).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (enabled) promoteFooter(chain.getThisObject(), chain.getArg(0), dropFooter, addHeaderView, "addFooter");
                    return result;
                }));
                android.util.Log.i("MyHyperModifier", "footer hooks installed");
            } catch (Throwable missing) {
                android.util.Log.i("MyHyperModifier", "dbg no footer hook " + missing);
            }
            try {
                final Method attached = type(homeRequest.getClassLoader(), "androidx.recyclerview.widget.RecyclerView$Adapter")
                        .getDeclaredMethod("onAttachedToRecyclerView",
                                type(homeRequest.getClassLoader(), "androidx.recyclerview.widget.RecyclerView"));
                handles.add(module.hook(attached).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object target = chain.getArg(0);
                    if (enabled && target instanceof android.view.View) {
                        viewer.set(target);
                        android.util.Log.i("MyHyperModifier", "adapter attached to " + target.getClass().getSimpleName());
                        final android.os.Handler guardHandler = new android.os.Handler(android.os.Looper.getMainLooper());
                        final int[] ticks = {0};
                        final Runnable guard = new Runnable() {
                            @Override public void run() {
                                if (!enabled) return;
                                if (ticks[0]++ > 600) { android.util.Log.i("MyHyperModifier", "entry guard finished"); return; }
                                try {
                                    Object host = target.getClass().getMethod("getAdapter").invoke(target);
                                    if (host != null && host.getClass().getSimpleName().contains("AppList")) syncEntryTop((android.view.View) target);
                                } catch (Throwable ignored) { }
                                guardHandler.postDelayed(this, 1000L);
                            }
                        };
                        guardHandler.postDelayed(guard, 2000L);
                    }
                    return chain.proceed();
                }));
            } catch (Throwable missing) {
                android.util.Log.i("MyHyperModifier", "dbg no attach hook " + missing);
            }
            try {
                final Method notifyChanged = type(homeRequest.getClassLoader(), "androidx.recyclerview.widget.RecyclerView$Adapter")
                        .getDeclaredMethod("notifyDataSetChanged");
                handles.add(module.hook(notifyChanged).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object adapter = chain.getThisObject();
                    if (enabled && adapter != null && adapter.getClass().getSimpleName().contains("AppList")) {
                        try { fixEntryList(adapter, false); }
                        catch (Throwable error) { HookDiagnostics.failure(PACKAGE, "入口置顶", error); }
                    }
                    return chain.proceed();
                }));
            } catch (Throwable missing) {
                android.util.Log.i("MyHyperModifier", "dbg no notify hook " + missing);
            }
        }
        void rollback() {
            enabled = false;
            failed.set(true);
            generation.incrementAndGet();
            snapshot = null;
            if (listening) {
                preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener);
                listening = false;
            }
            for (int i = handles.size() - 1; i >= 0; --i) {
                try { handles.get(i).unhook(); }
                catch (Throwable error) { HookDiagnostics.failure(PACKAGE, "本地小组件目录：回滚", error); }
            }
            handles.clear();
            worker.shutdownNow();
        }
        int homePage(Object frame) throws Throwable {
            for (int depth = 0; frame != null && depth < 6; ++depth) {
                if (homeRequest.isInstance(frame)) return requestPage.getInt(frame);
                if (Proxy.isProxyClass(frame.getClass())) {
                    InvocationHandler handler = Proxy.getInvocationHandler(frame);
                    if (handler instanceof ForwardingContinuation) {
                        frame = ((ForwardingContinuation) handler).target;
                        continue;
                    }
                }
                if (!baseContinuation.isInstance(frame)) return -1;
                frame = completion.invoke(frame);
            }
            return -1;
        }
        boolean cancelled(Object result) throws IllegalAccessException {
            return resultFailure.isInstance(result) && failureCause.get(result) instanceof java.util.concurrent.CancellationException;
        }
        void deliver(Object target, Object result) {
            try {
                Object job = contextElement.invoke(continuationContext.invoke(target), jobKey);
                if (job != null && !Boolean.TRUE.equals(jobActive.invoke(job))) {
                    // A cancelled caller must still unwind its finally blocks. Dropping the
                    // continuation here would strand its coroutine in a suspended state.
                    result = failureConstructor.newInstance(new java.util.concurrent.CancellationException("Local widget request cancelled"));
                }
                // Resume using the target's own dispatcher instead of assuming the main thread.
                Object destination = intercepted.getDeclaringClass().isInstance(target) ? intercepted.invoke(target) : target;
                resume.invoke(destination, result);
            } catch (Throwable error) { fail(error); }
        }
        void mergeAndDeliver(String pkg, Object target, Object original, int epoch, AtomicBoolean once) {
            if (!once.compareAndSet(false, true)) return;
            worker.execute(() -> {
                Object result = original;
                try {
                    // getPickerData returns Flow<Wrapper>, including its null/error cases.
                    // Rebuild only the verified native flowOf implementation; collect/emit,
                    // suspension and downstream cancellation remain entirely target-owned.
                    if (enabled && generation.get() == epoch) {
                        result = original == null ? details(pkg)
                                : detailFlow.map(original, value -> value == null || wrapperType.isInstance(value)
                                        ? mergeDetails(pkg, value) : value);
                    }
                } catch (Throwable error) { fail(error); }
                deliver(target, enabled && generation.get() == epoch ? result : original);
            });
        }
        @SuppressWarnings("unchecked")
        Object mergeDetails(String pkg, Object original) throws Throwable {
            Object local = details(pkg);
            List<Object> added = (List<Object>) responseList.get(local);
            if (added.isEmpty()) return original;
            if (!wrapperType.isInstance(original) || responseCode.getInt(original) != 0) return local;
            List<?> remote = (List<?>) responseList.get(original);
            if (remote == null || remote.isEmpty()) return local;
            LinkedHashSet<String> providers = new LinkedHashSet<>();
            ArrayList<Object> merged = new ArrayList<>(remote);
            for (Object row : remote) {
                Object widget = responseWidget.get(row);
                if (widget != null) providers.add(LocalWidgetCatalogPolicy.providerKey((String) responsePackage.get(row), (String) widgetProvider.get(widget)));
            }
            for (Object row : added) {
                Object widget = responseWidget.get(row);
                if (providers.add(LocalWidgetCatalogPolicy.providerKey((String) responsePackage.get(row), (String) widgetProvider.get(widget)))) merged.add(row);
            }
            if (merged.size() == remote.size()) return original;
            for (Field field : wrapperFields) if (!Modifier.isStatic(field.getModifiers())) field.set(local, field.get(original));
            responseList.set(local, merged);
            return local;
        }
        void expandRows(LocalWidgetCatalogPage rows) throws Throwable {
            if (!enabled || rows.epoch != generation.get()) return;
            Snapshot data = load(); Context app = context.get();
            if (data == null || app == null) return;
            LinkedHashMap<String, Object> merged = new LinkedHashMap<>();
            for (Object row : rows) {
                String pkg = (String) appPackage.get(row);
                if (rows.first || !data.apps.containsKey(pkg)) merged.putIfAbsent(pkg, row);
            }
            if (rows.first) for (Map.Entry<String, List<AppWidgetProviderInfo>> entry : data.apps.entrySet()) {
                String pkg = entry.getKey();
                if (merged.containsKey(pkg)) continue;
                try {
                    android.content.pm.ApplicationInfo info = app.getPackageManager().getApplicationInfo(pkg, 0);
                    String name = app.getPackageManager().getApplicationLabel(info).toString();
                    merged.put(pkg, appConstructor.newInstance("app", pkg, name, 0, "", "", entry.getValue().size(),
                            name, app.getPackageManager().getApplicationIcon(info), 0));
                } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { /* uninstalled during load */ }
            }
            rows.expand(new ArrayList<>(merged.values()));
        }
        void installPinRouting() {
            try {
                Class<?> activity = type(loader, ROOT + "business.home.pages.PickerHomeActivity");
                Method onCreate = exactMethod(activity, "onCreate", 1);
                Method onNewIntent = exactMethod(activity, "onNewIntent", 1);
                handles.add(module.hook(onCreate).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (enabled && !failed.get()) routePinDetail((android.app.Activity) chain.getThisObject());
                    return chain.proceed();
                }));
                handles.add(module.hook(onNewIntent).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (enabled && !failed.get()) routePinDetail((android.app.Activity) chain.getThisObject());
                    return chain.proceed();
                }));
                android.util.Log.i("MyHyperModifier", "pin routing installed");
            } catch (Throwable error) {
                android.util.Log.w("MyHyperModifier", "pin routing unavailable", error);
            }
        }

        /** HyperOS pins widgets by opening the assistant's certified detail page, which shows
         *  "being adapted" for every app outside MIUI's catalogue. Non-system apps go to the
         *  local catalogue instead, the list this module already pins to the top. */
        void routePinDetail(android.app.Activity activity) {
            if (activity == null) return;
            android.content.Intent intent = activity.getIntent();
            android.net.Uri data = intent == null ? null : intent.getData();
            if (data == null || !"widget".equals(data.getScheme()) || !"picker".equals(data.getAuthority())
                    || !"/detail".equals(data.getPath())) return;
            String pkg = data.getQueryParameter("packageName");
            if (pkg == null || pkg.isEmpty() || certified(activity, pkg)) return;
            // Keep the stock pin URI: the detail repository hook replaces the server's
            // "not adapted" error wrapper with the local widget rows for this package.
            android.util.Log.i("MyHyperModifier", "pin detail local pkg=" + pkg);
        }

        boolean certifiedPackage(String pkg) {
            if (pkg == null || pkg.startsWith("com.miui.") || pkg.startsWith("com.xiaomi.")) return true;
            Context app = context.get();
            if (app == null) return false;
            try {
                android.content.pm.ApplicationInfo info = app.getPackageManager().getApplicationInfo(pkg, 0);
                int flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM
                        | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
                return (info.flags & flags) != 0;
            } catch (android.content.pm.PackageManager.NameNotFoundException gone) {
                return true;
            }
        }

        boolean certified(android.app.Activity activity, String pkg) {
            if (pkg.startsWith("com.miui.") || pkg.startsWith("com.xiaomi.")) return true;
            try {
                android.content.pm.ApplicationInfo info = activity.getPackageManager().getApplicationInfo(pkg, 0);
                int flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM
                        | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
                return (info.flags & flags) != 0;
            } catch (android.content.pm.PackageManager.NameNotFoundException gone) {
                return true;
            }
        }

        void readEnabled() {
            boolean next = preferences.getBoolean("module_hooks_enabled", true)
                    && preferences.getBoolean("widgetkit_catalog_enabled", true);
            if (enabled != next) { enabled = next; generation.incrementAndGet(); snapshot = null; }
        }
        synchronized Snapshot load() throws Throwable {
            Context app = context.get();
            if (app == null) {
                app = (Context) application.get(null);
                if (app != null) context = new WeakReference<>(app.getApplicationContext());
            }
            if (app == null || !enabled) return null;
            if (!registered) {
                HookDiagnostics.attach(app);
                IntentFilter filter = new IntentFilter();
                filter.addAction(Intent.ACTION_PACKAGE_ADDED); filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
                filter.addAction(Intent.ACTION_PACKAGE_CHANGED); filter.addDataScheme("package");
                app.registerReceiver(new BroadcastReceiver() {
                    @Override public void onReceive(Context c, Intent intent) {
                        generation.incrementAndGet(); snapshot = null;
                    }
                }, filter, Context.RECEIVER_NOT_EXPORTED);
                registered = true;
            }
            Snapshot current = snapshot;
            if (current != null) return current;
            int epoch = generation.get();
            Map<String, AppWidgetProviderInfo> providers = new LinkedHashMap<>();
            Map<String, List<AppWidgetProviderInfo>> apps = new java.util.TreeMap<>();
            for (AppWidgetProviderInfo info : AppWidgetManager.getInstance(app).getInstalledProviders()) {
                // Current-profile catalogue only: never merge identical names across profiles.
                if (!Process.myUserHandle().equals(info.getProfile()) || info.provider == null) continue;
                String component = info.provider.flattenToString();
                if (providers.putIfAbsent(component, info) != null) continue;
                apps.computeIfAbsent(info.provider.getPackageName(), key -> new ArrayList<>()).add(info);
            }
            Snapshot next = new Snapshot(providers, apps);
            if (enabled && generation.get() == epoch) snapshot = next;
            return next;
        }
        Object details(String pkg) throws Throwable {
            if (pkg == null || pkg.isEmpty()) return emptyDetails("");
            Snapshot data = load(); Context app = context.get();
            if (data == null || app == null || !enabled) return emptyDetails(pkg);
            List<AppWidgetProviderInfo> providers = data.apps.getOrDefault(pkg, Collections.emptyList());
            String name;
            android.content.pm.ApplicationInfo appInfo;
            try {
                appInfo = app.getPackageManager().getApplicationInfo(pkg, 0);
                name = app.getPackageManager().getApplicationLabel(appInfo).toString();
            }
            catch (android.content.pm.PackageManager.NameNotFoundException gone) { return emptyDetails(pkg); }
            android.content.res.Resources resources = app.getResources();
            if (sizes == null || !sizes.configuration.equals(resources.getConfiguration()))
                sizes = new LocalWidgetCatalogSizes(resources, PACKAGE);
            List<Object> rows = new ArrayList<>();
            for (AppWidgetProviderInfo info : providers) {
                int style = sizes.select(info.targetCellWidth, info.targetCellHeight, info.minWidth, info.minHeight);
                if (style == 0) continue;
                int x = LocalWidgetCatalogSizes.spanX(style), y = LocalWidgetCatalogSizes.spanY(style);
                String preview = LocalWidgetCatalogPolicy.previewUri(app, pkg, info);
                Object widget = widgetConstructor.newInstance(info.provider.getClassName(),
                        info.loadLabel(app.getPackageManager()), "", preview, preview, rows.size(), x, y,
                        Collections.emptyList(), 1, false, null);
                Object detail = detailConstructor.newInstance(LocalWidgetCatalogPolicy.PREFIX + info.provider.flattenToString(),
                        "", 1, style, style, name, "", pkg, "", 0, "", "", "", "", "",
                        tipConstructor.newInstance("", ""), null, widget, null, Long.valueOf(0), null);
                localModels.prepareLocalDetail(detail);
                rows.add(detail);
            }
            return localModels.wrap(rows, pkg, name);
        }
        Object emptyDetails(String pkg) {
            try { return localModels.wrap(Collections.emptyList(), pkg, ""); }
            catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
        }
        void fail(Throwable error) {
            if (failed.compareAndSet(false, true)) {
                enabled = false;
                generation.incrementAndGet();
                snapshot = null;
                HookDiagnostics.failure(PACKAGE, "本地小组件目录", error);
            }
        }
    }
    private static final class ForwardingContinuation implements InvocationHandler {
        final Object target;
        final InvocationHandler delegate;
        ForwardingContinuation(Object target, InvocationHandler delegate) { this.target = target; this.delegate = delegate; }
        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            return delegate.invoke(proxy, method, args);
        }
    }
    private static final class Snapshot {
        final Map<String, AppWidgetProviderInfo> providers;
        final Map<String, List<AppWidgetProviderInfo>> apps;
        Snapshot(Map<String, AppWidgetProviderInfo> providers, Map<String, List<AppWidgetProviderInfo>> apps) {
            this.providers = Collections.unmodifiableMap(providers); this.apps = Collections.unmodifiableMap(apps);
        }
    }
    private static boolean empty(Object value) { return value == null || "".equals(value); }
    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    private static boolean isRecycler(Object value) { return value != null && value.getClass().getName().endsWith("RecyclerView"); }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name); field.setAccessible(true); return field;
    }
    private static void requireType(Field field, Class<?> expected) throws NoSuchFieldException {
        if (!expected.isAssignableFrom(field.getType()))
            throw new NoSuchFieldException(field.getDeclaringClass().getName() + "." + field.getName()
                    + ": expected " + expected.getName() + ", actual " + field.getType().getName());
    }
    private static Method exactMethod(Class<?> owner, String name, int parameters) throws NoSuchMethodException {
        for (Method method : owner.getDeclaredMethods()) if (method.getName().equals(name) && method.getParameterCount() == parameters) return method;
        throw new NoSuchMethodException(name);
    }
    private static Object invoke(Method method, Object target, Object[] args) throws Throwable {
        try { return method.invoke(target, args); } catch (InvocationTargetException error) { throw error.getCause(); }
    }
}
