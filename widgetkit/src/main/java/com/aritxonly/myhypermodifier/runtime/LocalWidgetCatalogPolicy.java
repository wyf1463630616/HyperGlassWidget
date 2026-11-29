package com.aritxonly.myhypermodifier;

import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;

import java.io.ByteArrayOutputStream;

/** Stable identities and the size vocabulary understood by the stock picker. */
final class LocalWidgetCatalogPolicy {
    static final String PREFIX = "mhm-local-widget:";
    private LocalWidgetCatalogPolicy() {}
    static boolean local(String value) { return value != null && value.startsWith(PREFIX); }
    static String previewUri(Context context, String pkg, AppWidgetProviderInfo info) {
        // Glide in the assistant cannot open another app's adaptive-icon XML through
        // android.resource, so hand it the decoded preview as a self-contained data URI.
        Drawable drawable = null;
        try { drawable = info.loadPreviewImage(context, context.getResources().getDisplayMetrics().densityDpi); }
        catch (Throwable ignored) { }
        if (drawable == null) {
            try { drawable = info.loadIcon(context, context.getResources().getDisplayMetrics().densityDpi); }
            catch (Throwable ignored) { }
        }
        if (drawable == null) {
            try { drawable = context.getPackageManager().getApplicationIcon(pkg); }
            catch (Throwable ignored) { }
        }
        if (drawable == null) return "android.resource://android/" + android.R.drawable.sym_def_app_icon;
        int width = Math.max(1, drawable.getIntrinsicWidth());
        int height = Math.max(1, drawable.getIntrinsicHeight());
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, width, height);
        drawable.draw(canvas);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, png);
        bitmap.recycle();
        return "data:image/png;base64," + Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP);
    }
    static String providerKey(String pkg, String name) {
        if (name.startsWith(".")) name = pkg + name;
        else if (name.indexOf('.') < 0) name = pkg + "." + name;
        return pkg + "/" + name;
    }
    static int style(int x, int y) {
        if (x == 1 && y == 1) return 9;
        if (x == 1 && y == 2) return 5;
        if (x == 2 && y == 1) return 6;
        if (x == 2 && y == 2) return 1;
        if (x == 2 && y == 3) return 7;
        if (x == 4 && y == 1) return 3;
        if (x == 4 && y == 2) return 2;
        if (x == 4 && y == 4) return 4;
        if (x == 8 && y == 4) return 8;
        return 0;
    }
}
