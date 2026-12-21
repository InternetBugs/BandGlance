package io.github.internetbugs.bandglance;

import static io.github.internetbugs.bandglance.GlanceChannel.*;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.Locale;

final class BandPanel extends BroadcastReceiver implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener {
    private static final String PANEL_TAG = "io.github.internetbugs.bandglance.panel";
    private final ImageView picture;
    private final MetricsView metrics;
    private final int originalHeight;
    private final int dataHeight;
    private final Context app;
    private boolean active;
    private boolean visible;
    private long request;
    private LocalDate day;
    private int retries;
    private static final java.util.Set<BandPanel> panels =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    static void bind(ViewGroup card) {
        try {
            View existing = card.findViewWithTag(PANEL_TAG);
            BandPanel panel = existing == null ? null : (BandPanel) existing.getTag(android.R.id.custom);
            boolean portrait = card.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
            if (!portrait || !isBand(card)) {
                if (panel != null) panel.remove();
                return;
            }
            if (panel != null) {
                panel.refresh();
                return;
            }
            View image = find(card, "device_item");
            if (!(image instanceof ImageView picture) || !(image.getParent() instanceof LinearLayout host)
                    || host.getOrientation() != LinearLayout.VERTICAL || image.getLayoutParams().height <= 0) return;
            new BandPanel(picture, host);
        } catch (RuntimeException | LinkageError error) {
            Log.w(TAG, "Card binding failed: " + error.getClass().getSimpleName());
        }
    }

    static boolean isBand(ViewGroup card) {
        View name = find(card, "device_name");
        if (name instanceof TextView text) {
            String label = text.getText().toString().toLowerCase(Locale.ROOT);
            if (label.contains("手环") || label.contains("手環") || label.contains("band")) return true;
        }
        try {
            Object device = card.getClass().getMethod("getDeviceInfo").invoke(card);
            if (device == null) return false;
            Object type = device.getClass().getField("devicesType").get(device);
            return "band".equals(type) || "bracelet".equals(type);
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private static View find(View root, String name) {
        int id = root.getResources().getIdentifier(name, "id", MILINK);
        return id == 0 ? null : root.findViewById(id);
    }

    BandPanel(ImageView picture, LinearLayout host) {
        this.picture = picture;
        app = host.getContext().getApplicationContext();
        originalHeight = picture.getLayoutParams().height;
        dataHeight = Math.round(originalHeight * 0.62f);
        TextView name = (TextView) find(host, "device_name");
        boolean dark = name == null || android.graphics.Color.valueOf(name.getCurrentTextColor()).luminance() > 0.45;
        metrics = new MetricsView(host.getContext(), dark);
        metrics.setTag(PANEL_TAG);
        metrics.setTag(android.R.id.custom, this);
        metrics.setVisibility(View.GONE);
        metrics.addOnAttachStateChangeListener(this);
        host.addView(metrics, host.indexOfChild(picture) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dataHeight));
        panels.add(this);
    }

    @Override public void onViewAttachedToWindow(View view) {
        try {
            IntentFilter filter = new IntentFilter(RESULT);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_DATE_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            app.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
            active = true;
            view.getViewTreeObserver().addOnPreDrawListener(this);
            refresh();
        } catch (RuntimeException error) {
            Log.w(TAG, "Card receiver unavailable: " + error.getClass().getSimpleName());
            hide();
        }
    }

    @Override public void onViewDetachedFromWindow(View view) {
        view.getViewTreeObserver().removeOnPreDrawListener(this);
        if (active) app.unregisterReceiver(this);
        active = false;
        hide();
    }

    @Override public boolean onPreDraw() {
        refresh();
        return true;
    }

    private void refresh() {
        if (!active) return;
        if (!picture.isShown() || !unlocked(app)) {
            hide();
        } else if (!visible || !LocalDate.now().equals(day)) {
            visible = true;
            day = LocalDate.now();
            metrics.show(null);
            resize(originalHeight - dataHeight);
            metrics.setVisibility(View.VISIBLE);
            request = SystemClock.elapsedRealtimeNanos();
            retries = 0;
            ask();
        }
    }

    private final Runnable retry = this::ask;

    private void ask() {
        if (!visible || !active || !unlocked(app)) return;
        try {
            send(app, READ, HEALTH, request, null);
            // Opening the panel can cold-start Mi Fitness's device process.
            if (++retries < 4) metrics.postDelayed(retry, retries * 500L);
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot request health data: " + error.getClass().getSimpleName());
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
            hide();
            return;
        }
        if (!RESULT.equals(intent.getAction())) {
            refresh();
            return;
        }
        if (!active || !visible || !HEALTH.equals(getSentFromPackage())
                || intent.getLongExtra(REQUEST_ID, 0) != request || !unlocked(app)) return;
        Stats stats = Stats.today(intent.getExtras());
        if (stats.size() > 0) metrics.removeCallbacks(retry);
        metrics.show(stats);
        Log.d(TAG, "Card refreshed, fields=" + stats.size());
    }

    private void hide() {
        if (!visible) return;
        visible = false;
        metrics.removeCallbacks(retry);
        metrics.setVisibility(View.GONE);
        metrics.show(null);
        resize(originalHeight);
    }

    private void resize(int height) {
        ViewGroup.LayoutParams params = picture.getLayoutParams();
        params.height = height;
        picture.setLayoutParams(params);
    }

    private void remove() {
        panels.remove(this);
        if (metrics.getParent() instanceof ViewGroup parent) parent.removeView(metrics);
    }

    static void removeAll() {
        for (BandPanel panel : new java.util.ArrayList<>(panels)) panel.remove();
    }
}
