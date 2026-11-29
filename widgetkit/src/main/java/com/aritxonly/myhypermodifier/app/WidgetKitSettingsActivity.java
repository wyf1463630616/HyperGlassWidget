package com.aritxonly.myhypermodifier;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Settings of the standalone widget module.
 *
 * <p>Three tabs mirror the previous modifier module: module defaults, per-app switches and
 * per-widget switches. Lists are searchable and ordered by how much the user already invested in
 * them: apps with an explicit rule come first, then apps that actually own a widget on the
 * launcher, then alphabetically.
 */
public final class WidgetKitSettingsActivity extends Activity {
    private static final String SETTINGS_FILE = "modifier_settings";
    private static final String KEY_MASTER = "widgetkit_enabled";
    private static final String KEY_CATALOG = "widgetkit_catalog_enabled";
    private static final String KEY_GLASS = "widget_glass_enabled";
    private static final String KEY_MATERIAL = "widget_glass_material";

    private static final int TAB_DEFAULT = 0, TAB_APPS = 1, TAB_WIDGETS = 2;

    private SharedPreferences preferences;
    private LinearLayout content;
    private ScrollView scroll;
    private TextView tabDefault, tabApps, tabWidgets;
    private LinearLayout[] navItems;
    private TextView[] navGlyphs, navLabels;
    private int tab = -1;

    private EditText appSearch, widgetSearch;
    private LinearLayout appsList, widgetsList;
    private TextView appsStatus, widgetsStatus;

    private final List<WidgetGlassSelectionStore.AppEntry> apps = new ArrayList<>();
    private DesktopWidgetPresence.Snapshot presence = new DesktopWidgetPresence.Snapshot();
    private boolean loaded;

    private String appQuery = "", widgetQuery = "";
    private float downX, downY;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        // Observe every gesture before the scroll view consumes it: horizontal flings switch tabs.
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
        } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
            float dx = event.getX() - downX, dy = event.getY() - downY;
            if (Math.abs(dx) > dp(64) && Math.abs(dx) > Math.abs(dy) * 2) {
                int target = dx < 0 ? Math.min(tab + 1, 2) : Math.max(tab - 1, 0);
                // Consume even at the first/last pane, otherwise the same gesture lands as a
                // click on whichever row happened to be under the finger.
                if (target != tab) showTab(target);
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // The framework action bar overlays the first rows of this page; the title is set below.
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        getWindow().setStatusBarColor(Color.parseColor("#F4F5F7"));
        getWindow().setNavigationBarColor(Color.parseColor("#F4F5F7"));
        try {
            android.view.WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        } catch (Throwable ignoredBars) { /* older vendor builds */ }
        // Vendor builds still key off the legacy visibility flags for status bar contrast.
        getWindow().getDecorView().setSystemUiVisibility(
                android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        preferences = getSharedPreferences(SETTINGS_FILE, MODE_PRIVATE);
        setContentView(buildShell());
        showTab(TAB_DEFAULT);
        loadInventory();
    }

    // region shell

    private View buildShell() {
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), 0);
        root.setBackgroundColor(Color.parseColor("#F4F5F7"));
        // HyperOS draws this window edge-to-edge: pad by the real status/navigation bars so the
        // title and the tab row never sit under the clock or the gesture bar.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            view.setPadding(dp(20), dp(14) + bars.top, dp(20), bars.bottom);
            return insets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("小组件");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("桌面小组件与玻璃背景 · 版本 " + BuildConfig.VERSION_NAME);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        subtitle.setAlpha(0.6f);
        subtitle.setPadding(0, dp(3), 0, 0);
        titles.addView(subtitle);
        header.addView(titles);

        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.bottomMargin = dp(6);
        root.addView(header, headerParams);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(16));
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(bottomBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    /** Floating bottom nav like the original modifier module: a white pill of icon+label items
     *  with the scope restart as a separate round button beside it. */
    private View bottomBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setPadding(dp(4), dp(6), dp(4), dp(10));

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(5), dp(5), dp(5), dp(5));
        pill.setBackground(roundStroke(Color.WHITE, 26, "#E3E5EA"));
        pill.setElevation(0);
        wrap.addView(pill, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String[] glyphs = {"⌂", "▤", "◫"};
        String[] labels = {"默认", "应用", "组件"};
        navItems = new LinearLayout[3];
        navGlyphs = new TextView[3];
        navLabels = new TextView[3];
        for (int index = 0; index < 3; index++) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(dp(10), dp(6), dp(10), dp(5));

            TextView glyph = new TextView(this);
            glyph.setText(glyphs[index]);
            glyph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            glyph.setGravity(Gravity.CENTER);
            glyph.setIncludeFontPadding(false);
            item.addView(glyph);

            TextView label = new TextView(this);
            label.setText(labels[index]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            label.setGravity(Gravity.CENTER);
            label.setIncludeFontPadding(false);
            label.setPadding(0, dp(1), 0, 0);
            item.addView(label);

            final int which = index;
            item.setOnClickListener(view -> showTab(which));
            navItems[index] = item;
            navGlyphs[index] = glyph;
            navLabels[index] = label;
            pill.addView(item, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        tabDefault = navLabels[0];
        tabApps = navLabels[1];
        tabWidgets = navLabels[2];

        TextView restart = new TextView(this);
        restart.setText("↻");
        restart.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        restart.setTextColor(Color.parseColor("#333338"));
        restart.setGravity(Gravity.CENTER);
        restart.setIncludeFontPadding(false);
        restart.setBackground(roundStroke(Color.WHITE, 24, "#E3E5EA"));
        restart.setElevation(0);
        restart.setOnClickListener(view -> showRestartDialog());
        LinearLayout.LayoutParams restartParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        restartParams.setMarginStart(dp(10));
        wrap.addView(restart, restartParams);

        return wrap;
    }

    private android.graphics.drawable.GradientDrawable round(int color, int radiusDp) {
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    /** Same pill without an elevation shadow, so nothing is cast onto the content above the bar. */
    private android.graphics.drawable.GradientDrawable roundStroke(int color, int radiusDp, String stroke) {
        android.graphics.drawable.GradientDrawable shape = round(color, radiusDp);
        shape.setStroke(dp(1), Color.parseColor(stroke));
        return shape;
    }

    private TextView tabView(String label) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, dp(9), 0, dp(9));
        view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private LinearLayout.LayoutParams weightParams(int endMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginEnd(endMargin);
        return params;
    }

    private void showTab(int which) {
        if (which == tab) return;
        boolean forward = which > tab;
        tab = which;
        paintTabs();
        content.removeAllViews();
        refreshPane();
        animatePane(forward);
    }

    /** Slides the freshly built pane in from the direction the user swiped, instead of swapping instantly. */
    private void animatePane(boolean forward) {
        if (scroll == null) return;
        float distance = getResources().getDisplayMetrics().widthPixels * 0.16f;
        scroll.animate().cancel();
        scroll.setTranslationX(forward ? distance : -distance);
        scroll.setAlpha(0.45f);
        scroll.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                .start();
    }

    private void paintTabs() {
        for (int index = 0; index < navItems.length; index++) {
            boolean active = index == tab;
            navItems[index].setBackground(active ? round(Color.parseColor("#ECEDEF"), 18) : null);
            int tint = active ? Color.parseColor("#1A1A1A") : Color.parseColor("#8A8A90");
            navGlyphs[index].setTextColor(tint);
            navLabels[index].setTextColor(tint);
            navLabels[index].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private GradientDrawable pill(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(14));
        return shape;
    }

    private void refreshPane() {
        content.removeAllViews();
        if (tab == TAB_DEFAULT) buildDefaultPane();
        else if (tab == TAB_APPS) buildAppsPane();
        else buildWidgetsPane();
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    // endregion

    // region 默认设置

    private void buildDefaultPane() {
        content.addView(sectionTitle("模块"));
        content.addView(switchRow("总开关", "关闭后本模块全部 Hook 停止生效", KEY_MASTER, true));
        content.addView(switchRow("安卓组件入口置顶",
                "在桌面「全部应用」里把安卓小组件入口固定排在最前，方便直接添加三方组件", KEY_CATALOG, true));
        content.addView(switchRow("小组件玻璃背景", "为桌面上的安卓小组件启用玻璃材质", KEY_GLASS, false));

        content.addView(sectionTitle("默认材质"));
        View hint = body("应用默认不启用；组件默认跟随所属应用。这里的材质只在打开开关时套用，优先级：组件 > 应用 > 关闭。");
        hint.setPadding(0, dp(2), 0, dp(8));
        content.addView(hint);

        int mode = preferences.getInt(KEY_MATERIAL, WidgetGlassStyles.TINTED);
        content.addView(materialRow(WidgetGlassStyles.TINTED,
                "系统默认高级材质底", "保留系统给小组件的高级材质，只叠加模糊，观感最接近官方组件", mode));
        content.addView(materialRow(WidgetGlassStyles.CLEAR,
                "通透玻璃材质底", "清掉组件自带的底色，改为纯通透玻璃，适合全透明的第三方组件", mode));

        content.addView(sectionTitle("生效方式"));
        content.addView(body("开关写入后会同步到桌面进程；桌面与系统界面需重启对应作用域才读取新配置，"
                + "修改后建议重启桌面（长按桌面 → 桌面设置里的重启，或直接重启手机）。"));
    }

    private View materialRow(int value, String title, String description, int current) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(card());

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        text.addView(heading);

        TextView sub = new TextView(this);
        sub.setText(description);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setAlpha(0.65f);
        sub.setPadding(0, dp(3), dp(8), 0);
        text.addView(sub);
        row.addView(text);

        TextView mark = new TextView(this);
        mark.setText(current == value ? "✓" : "");
        mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        mark.setTextColor(Color.parseColor("#2E6BEA"));
        mark.setGravity(Gravity.CENTER);
        mark.setMinWidth(dp(24));
        row.addView(mark);

        row.setOnClickListener(view -> {
            preferences.edit().putInt(KEY_MATERIAL, value).commit();
            // Apps that were enabled through their switch follow the new default immediately.
            WidgetGlassSelectionStore.applyDefaultMaterial(this, value);
            refreshPane();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        row.setLayoutParams(params);
        return row;
    }

    // endregion

    // region 应用设置

    private void buildAppsPane() {
        appSearch = searchField("搜索应用、包名", appQuery, text -> {
            appQuery = text;
            renderApps();
        });
        content.addView(appSearch);
        appsStatus = (TextView) body("");
        appsStatus.setPadding(0, dp(6), 0, dp(6));
        content.addView(appsStatus);
        appsList = new LinearLayout(this);
        appsList.setOrientation(LinearLayout.VERTICAL);
        content.addView(appsList);
        renderApps();
    }

    private void renderApps() {
        if (appsList == null) return;
        appsList.removeAllViews();
        if (!loaded) {
            appsStatus.setText("正在读取已安装的小组件…");
            return;
        }
        List<WidgetGlassSelectionStore.AppEntry> visible = new ArrayList<>();
        String query = appQuery == null ? "" : appQuery.trim().toLowerCase(Locale.ROOT);
        Map<String, Integer> rules = WidgetGlassSelectionStore.rules(this);
        for (WidgetGlassSelectionStore.AppEntry app : apps) {
            if (!query.isEmpty() && !app.label.toLowerCase(Locale.ROOT).contains(query)
                    && !app.packageName.toLowerCase(Locale.ROOT).contains(query)) continue;
            visible.add(app);
        }
        visible.sort((left, right) -> {
            int leftRank = rank(left, rules), rightRank = rank(right, rules);
            if (leftRank != rightRank) return Integer.compare(leftRank, rightRank);
            return left.label.compareToIgnoreCase(right.label);
        });
        String presenceNote = presence.error == null ? "" : " · " + presence.error;
        appsStatus.setText(visible.isEmpty() ? "没有匹配的应用"
                : "共 " + visible.size() + " 个应用 · 置顶依次为已启用、已添加未启用、未添加" + presenceNote);
        int lastGroup = -1;
        for (WidgetGlassSelectionStore.AppEntry app : visible) {
            int group = rank(app, rules);
            if (group != lastGroup) {
                addGroupHeader(appsList, group == 0 ? "已启用"
                        : group == 1 ? "已添加未启用" : "未添加");
                lastGroup = group;
            }
            appsList.addView(appRow(app, rules));
        }
    }

    private int rank(WidgetGlassSelectionStore.AppEntry app, Map<String, Integer> rules) {
        boolean explicit = rules.get(app.packageName) != null && rules.get(app.packageName) != WidgetGlassStyles.OFF;
        if (!explicit) {
            for (WidgetGlassSelectionStore.WidgetEntry widget : app.widgets) {
                Integer mode = rules.get(app.packageName + "/" + widget.provider.getClassName());
                if (mode != null && mode != WidgetGlassStyles.OFF) { explicit = true; break; }
            }
        }
        boolean onDesktop = presence.count(app.packageName) > 0;
        return explicit ? 0 : (onDesktop ? 1 : 2);
    }

    /** Section label plus a hairline, so "已启用 / 桌面已添加 / 未添加" stay visually separated. */
    private void addGroupHeader(LinearLayout list, String label) {
        if (list.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(Color.parseColor("#1A000000"));
            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            lineParams.topMargin = dp(12);
            lineParams.bottomMargin = dp(6);
            list.addView(line, lineParams);
        }
        TextView header = new TextView(this);
        header.setText(label);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextColor(Color.parseColor("#8A8A8E"));
        header.setPadding(dp(4), dp(8), dp(4), dp(6));
        list.addView(header);
    }

    private View appRow(WidgetGlassSelectionStore.AppEntry app, Map<String, Integer> rules) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setBackground(card());

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView heading = new TextView(this);
        heading.setText(app.label);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        text.addView(heading);

        TextView detail = new TextView(this);
        int appState = WidgetGlassSelectionStore.appMode(this, app);
        String state = describeMode(appState);
        int onDesktop = presence.count(app.packageName);
        detail.setText(app.packageName + " · " + app.widgets.size() + " 个组件 · " + state
                + (onDesktop > 0 ? " · 桌面 " + onDesktop : ""));
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        detail.setTextColor(modeTint(appState));
        detail.setPadding(0, dp(3), 0, 0);
        text.addView(detail);
        row.addView(text);

        WidgetKitSwitch toggle = new WidgetKitSwitch(this);
        toggle.setChecked(appState != WidgetGlassStyles.OFF);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            WidgetGlassSelectionStore.setMode(this, app.packageName,
                    checked ? defaultMaterial() : WidgetGlassStyles.OFF);
            int now = WidgetGlassSelectionStore.appMode(this, app);
            detail.setTextColor(modeTint(now));
            detail.setText(app.packageName + " · " + app.widgets.size() + " 个组件 · "
                    + describeMode(now)
                    + (onDesktop > 0 ? " · 桌面 " + onDesktop : ""));
            // Rebuild the list so the row also moves into the matching 已启用/未启用 group.
            row.postDelayed(() -> {
                if (!isFinishing()) renderApps();
            }, 80);
        });
        row.addView(toggle);

        row.setOnClickListener(view -> toggle.setChecked(!toggle.isChecked()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        row.setLayoutParams(params);
        return row;
    }

    // endregion

    // region 组件设置

    private void buildWidgetsPane() {
        widgetSearch = searchField("搜索组件、应用名", widgetQuery, text -> {
            widgetQuery = text;
            renderWidgets();
        });
        content.addView(widgetSearch);
        widgetsStatus = (TextView) body("");
        widgetsStatus.setPadding(0, dp(6), 0, dp(6));
        content.addView(widgetsStatus);
        widgetsList = new LinearLayout(this);
        widgetsList.setOrientation(LinearLayout.VERTICAL);
        content.addView(widgetsList);
        renderWidgets();
    }

    private void renderWidgets() {
        if (widgetsList == null) return;
        widgetsList.removeAllViews();
        if (!loaded) {
            widgetsStatus.setText("正在读取已安装的小组件…");
            return;
        }
        String query = widgetQuery == null ? "" : widgetQuery.trim().toLowerCase(Locale.ROOT);
        Map<String, Integer> rules = WidgetGlassSelectionStore.rules(this);

        List<Row> rows = new ArrayList<>();
        for (WidgetGlassSelectionStore.AppEntry app : apps) {
            for (WidgetGlassSelectionStore.WidgetEntry widget : app.widgets) {
                String component = app.packageName + "/" + widget.provider.getClassName();
                String haystack = (app.label + " " + app.packageName + " " + widget.label + " " + component)
                        .toLowerCase(Locale.ROOT);
                if (!query.isEmpty() && !haystack.contains(query)) continue;
                boolean explicit = rules.containsKey(component);
                boolean onDesktop = presence.onDesktop(app.packageName, widget.provider.getClassName());
                boolean appOn = WidgetGlassSelectionStore.appMode(this, app) != WidgetGlassStyles.OFF;
                int mode = WidgetGlassSelectionStore.widgetMode(this, app, widget);
                int weight = onDesktop ? 0 : 1;
                rows.add(new Row(app, widget, component, mode, weight, appOn, onDesktop));
            }
        }
        rows.sort((left, right) -> {
            if (left.weight != right.weight) return Integer.compare(left.weight, right.weight);
            int byApp = left.app.label.compareToIgnoreCase(right.app.label);
            return byApp != 0 ? byApp : left.widget.label.compareToIgnoreCase(right.widget.label);
        });
        String presenceNote = presence.error == null ? "" : " · " + presence.error;
        widgetsStatus.setText(rows.isEmpty() ? "没有匹配的组件"
                : "共 " + rows.size() + " 个组件 · 置顶依次为已添加、未添加" + presenceNote);
        int lastGroup = -1;
        for (Row row : rows) {
            if (row.weight != lastGroup) {
                addGroupHeader(widgetsList, row.weight == 0 ? "已添加" : "未添加");
                lastGroup = row.weight;
            }
            widgetsList.addView(widgetRow(row, rules));
        }
    }

    private static final class Row {
        final WidgetGlassSelectionStore.AppEntry app;
        final WidgetGlassSelectionStore.WidgetEntry widget;
        final String component;
        int mode;
        final int weight;
        final boolean appOn, onDesktop;

        Row(WidgetGlassSelectionStore.AppEntry app, WidgetGlassSelectionStore.WidgetEntry widget,
                String component, int mode, int weight, boolean appOn, boolean onDesktop) {
            this.app = app;
            this.widget = widget;
            this.component = component;
            this.mode = mode;
            this.weight = weight;
            this.appOn = appOn;
            this.onDesktop = onDesktop;
        }
    }

    private View widgetRow(Row row, Map<String, Integer> rules) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.HORIZONTAL);
        block.setGravity(Gravity.CENTER_VERTICAL);
        block.setPadding(dp(14), dp(10), dp(14), dp(10));
        block.setBackground(card());

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView heading = new TextView(this);
        heading.setText(row.widget.label);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        Integer own = WidgetGlassSelectionStore.widgetRule(this, row.component);
        heading.setTextColor(own != null && own == WidgetGlassStyles.OFF
                ? Color.parseColor("#9A9A9E") : Color.parseColor("#1A1A1A"));
        text.addView(heading);

        TextView detail = new TextView(this);
        detail.setText(widgetDetail(row, own));
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        detail.setTextColor(modeTint(own));
        detail.setPadding(0, dp(3), 0, 0);
        text.addView(detail);
        block.addView(text);

        // One control only: 跟随应用 → 系统 → 通透 → 不启用 → 跟随应用.
        TextView effect = new TextView(this);
        effect.setText(effectLabel(own));
        effect.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        effect.setTypeface(Typeface.DEFAULT_BOLD);
        effect.setTextColor(modeTint(own));
        effect.setGravity(Gravity.CENTER);
        effect.setPadding(dp(14), dp(9), dp(14), dp(9));
        effect.setClickable(true);
        effect.setFocusable(true);
        effect.setBackground(pill(modeTintSoft(own)));
        effect.setOnClickListener(view -> {
            android.util.Log.d("MHM玻璃设置", "pill click " + row.component);
            Integer current = WidgetGlassSelectionStore.widgetRule(this, row.component);
            if (current == null) {
                WidgetGlassSelectionStore.setMode(this, row.component, defaultMaterial());
            } else if (current == WidgetGlassStyles.TINTED) {
                WidgetGlassSelectionStore.setMode(this, row.component, WidgetGlassStyles.CLEAR);
            } else if (current == WidgetGlassStyles.CLEAR) {
                WidgetGlassSelectionStore.setMode(this, row.component, WidgetGlassStyles.OFF);
            } else {
                WidgetGlassSelectionStore.clearMode(this, row.component);
            }
            // Widget rows keep their position: only the pill, heading and detail repaint.
            Integer now = WidgetGlassSelectionStore.widgetRule(this, row.component);
            effect.setText(effectLabel(now));
            effect.setTextColor(modeTint(now));
            effect.setBackground(pill(modeTintSoft(now)));
            detail.setText(widgetDetail(row, now));
            detail.setTextColor(modeTint(now));
            heading.setTextColor(now != null && now == WidgetGlassStyles.OFF
                    ? Color.parseColor("#9A9A9E") : Color.parseColor("#1A1A1A"));
        });
        effect.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        block.addView(effect);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        block.setLayoutParams(params);
        return block;
    }

    private String widgetDetail(Row row, Integer mode) {
        return row.app.label + " · " + row.widget.provider.getClassName()
                + " · " + effectLabel(mode)
                + (row.onDesktop ? " · 桌面已有" : "")
                + (row.appOn ? "" : " · 应用已关");
    }

    // endregion

    /** Only the system processes this module hooks are offered; third-party apps are excluded. */
    private void showRestartDialog() {
        final String[] names = {"桌面", "负一屏", "系统界面"};
        final String[] packages = {"com.miui.home", "com.miui.personalassistant", "com.android.systemui"};
        final boolean[] checked = {true, true, true};

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(22), dp(24), dp(18));
        GradientDrawable card = new GradientDrawable();
        card.setColor(Color.WHITE);
        card.setCornerRadius(dp(22));
        root.setBackground(card);

        TextView title = new TextView(this);
        title.setText("重启作用域");
        title.setTextColor(Color.parseColor("#1B1B1F"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("勾选需要重新加载模块的进程");
        subtitle.setTextColor(Color.parseColor("#8A8F99"));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        subtitle.setPadding(0, dp(4), 0, dp(12));
        root.addView(subtitle);

        for (int index = 0; index < names.length; index++) {
            if (index > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(Color.parseColor("#EFF1F4"));
                root.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(10), 0, dp(10));
            TextView label = new TextView(this);
            label.setText(names[index]);
            label.setTextColor(Color.parseColor("#1B1B1F"));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            row.addView(label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            WidgetKitSwitch toggle = new WidgetKitSwitch(this);
            toggle.setChecked(checked[index], false);
            final int slot = index;
            toggle.setOnCheckedChangeListener((view, value) -> checked[slot] = value);
            row.addView(toggle, new LinearLayout.LayoutParams(dp(42), dp(26)));
            root.addView(row);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, dp(16), 0, 0);

        TextView cancel = new TextView(this);
        cancel.setText("取消");
        cancel.setTextColor(Color.parseColor("#6A707A"));
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(18), dp(10), dp(18), dp(10));
        cancel.setOnClickListener(v -> dialog.dismiss());
        actions.addView(cancel);

        TextView restart = new TextView(this);
        restart.setText("重启");
        restart.setTextColor(Color.WHITE);
        restart.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        restart.setTypeface(Typeface.DEFAULT_BOLD);
        restart.setGravity(Gravity.CENTER);
        restart.setPadding(dp(26), dp(10), dp(26), dp(10));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Color.parseColor("#2E6BEA"));
        pill.setCornerRadius(dp(19));
        restart.setBackground(pill);
        restart.setOnClickListener(v -> {
            dialog.dismiss();
            restartScopes(packages, checked);
        });
        LinearLayout.LayoutParams restartParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        restartParams.leftMargin = dp(8);
        actions.addView(restart, restartParams);
        root.addView(actions);

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.dimAmount = 0.4f;
            attributes.width = Math.round(getResources().getDisplayMetrics().widthPixels * 0.88f);
            attributes.height = WindowManager.LayoutParams.WRAP_CONTENT;
            window.setAttributes(attributes);
        }
        dialog.show();
    }

    private void restartScopes(String[] packages, boolean[] selected) {
        new Thread(() -> {
            List<String> restarted = new ArrayList<>();
            List<String> failed = new ArrayList<>();
            for (int index = 0; index < packages.length; index++) {
                if (!selected[index]) continue;
                String packageName = packages[index];
                try {
                    // The assistant runs the picker in a separate :picker process; killing only
                    // the main process would leave the old Hook active on the widget page.
                    String command = "kill -9 $(pidof " + packageName + ")";
                    if ("com.miui.personalassistant".equals(packageName))
                        command += " $(pidof " + packageName + ":picker)";
                    command += " 2>/dev/null || true";
                    Process process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
                    int code = process.waitFor();
                    if (code == 0) restarted.add(scopeLabel(packageName)); else failed.add(scopeLabel(packageName));
                } catch (Throwable error) {
                    failed.add(scopeLabel(packageName));
                }
            }
            String message;
            if (restarted.isEmpty()) message = "重启失败，请在 root 管理里允许本模块使用 su";
            else message = "已重启：" + String.join("、", restarted)
                    + (failed.isEmpty() ? "" : "；失败：" + String.join("、", failed));
            runOnUiThread(() -> android.widget.Toast.makeText(this, message,
                    android.widget.Toast.LENGTH_LONG).show());
        }, "widgetkit-restart-scope").start();
    }

    private String scopeLabel(String packageName) {
        if ("com.miui.home".equals(packageName)) return "桌面";
        if ("com.miui.personalassistant".equals(packageName)) return "负一屏";
        if ("com.android.systemui".equals(packageName)) return "系统界面";
        return packageName;
    }

    private int defaultMaterial() {
        return preferences.getInt(KEY_MATERIAL, WidgetGlassStyles.TINTED);
    }

    /** Label of the four-state widget pill: 跟随应用 is the unset state. */
    private String effectLabel(Integer mode) {
        if (mode == null) return "跟随应用";
        return describeMode(mode);
    }

    private String describeMode(int mode) {
        if (mode == WidgetGlassStyles.OFF) return "不启用";
        if (mode == WidgetGlassStyles.CLEAR) return "通透玻璃";
        return "系统高级材质";
    }

    /** Text colour per state: neutral grey = follow, blue = system, purple = clear, red = off. */
    private int modeTint(Integer mode) {
        if (mode == null) return Color.parseColor("#6E6E73");
        if (mode == WidgetGlassStyles.OFF) return Color.parseColor("#B3261E");
        if (mode == WidgetGlassStyles.CLEAR) return Color.parseColor("#7A4DE8");
        return Color.parseColor("#2E6BEA");
    }

    private int modeTintSoft(Integer mode) {
        if (mode == null) return Color.parseColor("#EDEFF3");
        if (mode == WidgetGlassStyles.OFF) return Color.parseColor("#FBE7E5");
        if (mode == WidgetGlassStyles.CLEAR) return Color.parseColor("#EFE9FF");
        return Color.parseColor("#E4EDFF");
    }

    private void loadInventory() {
        Thread worker = new Thread(() -> {
            List<WidgetGlassSelectionStore.AppEntry> result = new ArrayList<>();
            DesktopWidgetPresence.Snapshot snapshot;
            Throwable failure = null;
            try {
                result = WidgetGlassSelectionStore.apps(this);
            } catch (Throwable error) {
                failure = error;
            }
            snapshot = DesktopWidgetPresence.request(this);
            final List<WidgetGlassSelectionStore.AppEntry> loadedApps = result;
            final DesktopWidgetPresence.Snapshot builtSnapshot = snapshot;
            final Throwable problem = failure;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                apps.clear();
                apps.addAll(loadedApps);
                presence = builtSnapshot;
                loaded = true;
                if (problem != null) {
                    appsStatus.setText("读取失败：" + problem.getMessage());
                }
                refreshPane();
            });
        }, "widgetkit-settings-inventory");
        worker.start();
    }

    // region widgets

    private View sectionTitle(String label) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setAlpha(0.55f);
        view.setPadding(0, dp(16), 0, dp(4));
        return view;
    }

    private View body(String label) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        view.setAlpha(0.6f);
        view.setLineSpacing(dp(2), 1f);
        return view;
    }

    private GradientDrawable card() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setStroke(dp(1), Color.parseColor("#1F000000"));
        shape.setCornerRadius(dp(12));
        return shape;
    }

    private View switchRow(String title, String description, String key, boolean fallback) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setBackground(card());

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        text.addView(heading);

        TextView detail = new TextView(this);
        detail.setText(description);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        detail.setAlpha(0.65f);
        detail.setPadding(0, dp(3), 0, 0);
        text.addView(detail);
        row.addView(text);

        WidgetKitSwitch toggle = new WidgetKitSwitch(this);
        toggle.setChecked(preferences.getBoolean(key, fallback));
        toggle.setOnCheckedChangeListener((button, checked) ->
                preferences.edit().putBoolean(key, checked).commit());
        row.addView(toggle);
        row.setOnClickListener(view -> toggle.setChecked(!toggle.isChecked()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        row.setLayoutParams(params);
        return row;
    }

    private EditText searchField(String hint, String initial, java.util.function.Consumer<String> onChange) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setText(initial);
        field.setSingleLine(true);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        field.setPadding(dp(12), dp(8), dp(12), dp(8));
        field.setBackground(card());
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                onChange.accept(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        return field;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }

    // endregion
}
















