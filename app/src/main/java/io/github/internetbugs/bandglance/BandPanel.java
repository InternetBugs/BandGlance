package io.github.internetbugs.bandglance;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.internetbugs.bandglance.GlanceChannel.*;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

final class BandPanel extends BroadcastReceiver implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener {
    private static final int MATERIAL_PANEL_IDLE = 2;
    private static final int EXPAND_DP = 132;
    private static final int EXPANDED_PICTURE_SHRINK_DP = 92;
    private static final int COMPACT_METRICS_DP = 116;

    private static final Set<BandPanel> panels = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ViewGroup, Integer> expandedCards = new WeakHashMap<>();
    private static final Set<View> fusedSynergy = Collections.newSetFromMap(new WeakHashMap<>());

    private final ViewGroup card;
    private final ImageView picture;
    private final LinearLayout pictureHost;
    private final ViewGroup ringing;
    private final View ringingCard;
    private final View ringingContainer;
    private final ClassLoader hostLoader;
    private final LinearLayout unifiedCard;
    private final MetricsView metrics;
    private final View divider;
    private final int originalHeight;
    private final float cornerRadius;
    private final int sideMargin;
    private final boolean dark;
    private final Context app;

    // Saved original SynergyView state for lossless lock-screen / hot-reload restoration.
    private ViewGroup ringingOriginalParent;
    private ViewGroup.LayoutParams ringingOriginalParams;
    private int savedCardMarginStart;
    private int savedCardMarginEnd;
    private float savedCardRadius = -1f;
    private Drawable savedContainerBg;
    private ViewOutlineProvider savedContainerOutline;
    private boolean savedContainerClip;

    private boolean active;
    private boolean visible;
    private boolean fused;
    private long request;
    private LocalDate day;
    private int retries;

    static void bind(ViewGroup card, ClassLoader hostLoader) {
        try {
            View image = find(card, "device_item");
            BandPanel panel = null;
            for (BandPanel candidate : panels) {
                if (candidate.picture == image) {
                    panel = candidate;
                    break;
                }
            }
            boolean portrait = card.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
            if (!portrait || !isBand(card)) {
                if (panel != null) panel.remove();
                return;
            }
            if (panel != null) {
                panel.refresh();
                return;
            }
            if (!(image instanceof ImageView picture) || !(image.getParent() instanceof LinearLayout host)
                    || host.getOrientation() != LinearLayout.VERTICAL || image.getLayoutParams().height <= 0) return;
            View ringingView = find(card, "ringing_view");
            ViewGroup ringingGroup = ringingView instanceof ViewGroup group ? group : null;
            new BandPanel(card, picture, host, ringingGroup, hostLoader);
        } catch (RuntimeException | LinkageError error) {
            Log.w(TAG, "Card binding failed", error);
        }
    }

    static int expandHeight(ViewGroup card, int baseHeight) {
        try {
            boolean portrait = card.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
            if (portrait && isBand(card) && unlocked(card.getContext())) {
                int extra = dp(card, EXPAND_DP);
                expandedCards.put(card, extra);
                return baseHeight + extra;
            }
            expandedCards.remove(card);
        } catch (RuntimeException | LinkageError error) {
            Log.w(TAG, "Height expansion skipped", error);
        }
        return baseHeight;
    }

    static boolean suppressSynergyIdle(View synergyView, int style, ClassLoader hostLoader) {
        if (style != MATERIAL_PANEL_IDLE || !fusedSynergy.contains(synergyView)) return false;
        View container = find(synergyView, "item_container");
        if (container != null) {
            clearMaterial(container, hostLoader);
            container.setBackground(null);
        }
        return true;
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
        if (id == 0) id = root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
        return id == 0 ? null : root.findViewById(id);
    }

    BandPanel(ImageView picture, LinearLayout host) {
        this(host, picture, host, null, null);
    }

    BandPanel(ViewGroup card, ImageView picture, LinearLayout pictureHost, ViewGroup ringing, ClassLoader hostLoader) {
        this.card = card;
        this.picture = picture;
        this.pictureHost = pictureHost;
        this.ringing = ringing;
        this.ringingCard = ringing == null ? null : find(ringing, "item_cardview");
        this.ringingContainer = ringing == null ? null : find(ringing, "item_container");
        this.hostLoader = hostLoader;
        this.app = pictureHost.getContext().getApplicationContext();
        this.originalHeight = picture.getLayoutParams().height;

        TextView name = (TextView) find(card, "device_name");
        this.dark = name == null || android.graphics.Color.valueOf(name.getCurrentTextColor()).luminance() > 0.45;
        this.cornerRadius = resolveCornerRadius(pictureHost, ringingCard);
        this.sideMargin = resolveSideMargin(pictureHost, ringingCard);

        Context context = pictureHost.getContext();
        this.unifiedCard = new LinearLayout(context);
        this.unifiedCard.setOrientation(LinearLayout.VERTICAL);
        this.unifiedCard.setClipToOutline(true);
        this.unifiedCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadius);
            }
        });

        this.metrics = new MetricsView(context, dark);
        this.unifiedCard.addView(this.metrics, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        this.divider = new View(context);
        this.divider.setBackgroundColor(dark ? 0x1affffff : 0x14000000);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                MATCH_PARENT, Math.max(1, Math.round(0.75f * context.getResources().getDisplayMetrics().density)));
        dividerParams.setMarginStart(dp(pictureHost, 16));
        dividerParams.setMarginEnd(dp(pictureHost, 16));
        this.divider.setVisibility(View.GONE);
        this.unifiedCard.addView(this.divider, dividerParams);

        panels.add(this);
        picture.addOnAttachStateChangeListener(this);
        if (picture.isAttachedToWindow()) onViewAttachedToWindow(picture);
    }

    @Override public void onViewAttachedToWindow(View view) {
        if (active) return;
        try {
            IntentFilter filter = new IntentFilter(RESULT);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_DATE_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            app.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
            active = true;
            picture.getViewTreeObserver().addOnPreDrawListener(this);
            refresh();
        } catch (RuntimeException error) {
            Log.w(TAG, "Card receiver unavailable: " + error.getClass().getSimpleName());
            hide();
        }
    }

    @Override public void onViewDetachedFromWindow(View view) {
        picture.getViewTreeObserver().removeOnPreDrawListener(this);
        if (active) app.unregisterReceiver(this);
        active = false;
        hide();
    }

    @Override public boolean onPreDraw() {
        // Avoid cross-process lock checks on every frame of the panel animation.
        if (picture.isShown() != visible) refresh();
        return true;
    }

    private void refresh() {
        if (!active) return;
        if (!picture.isShown() || !unlocked(app)) {
            hide();
        } else if (!visible || !LocalDate.now().equals(day)) {
            metrics.removeCallbacks(retry);
            visible = true;
            day = LocalDate.now();
            metrics.show(null);
            mount();
            request = SystemClock.elapsedRealtimeNanos();
            retries = 0;
            ask();
        }
    }

    private void mount() {
        if (!fused) {
            if (ringing != null && ringing.getParent() instanceof LinearLayout contentRoot && contentRoot != unifiedCard) {
                ringingOriginalParent = contentRoot;
                ringingOriginalParams = ringing.getLayoutParams();
                int index = contentRoot.indexOfChild(ringing);
                saveRingingStyling();

                contentRoot.removeView(ringing);
                LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                cardParams.setMarginStart(sideMargin);
                cardParams.setMarginEnd(sideMargin);
                cardParams.topMargin = dp(pictureHost, 4);
                contentRoot.addView(unifiedCard, index, cardParams);

                divider.setVisibility(View.VISIBLE);
                unifiedCard.addView(ringing, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
                flattenRingingForUnifiedCard();
                fusedSynergy.add(ringing);
                applyUnifiedSurface();
                fused = true;
            } else if (unifiedCard.getParent() == null) {
                LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                cardParams.setMarginStart(sideMargin);
                cardParams.setMarginEnd(sideMargin);
                cardParams.topMargin = dp(pictureHost, 4);
                cardParams.bottomMargin = dp(pictureHost, 8);
                divider.setVisibility(View.GONE);
                pictureHost.addView(unifiedCard, pictureHost.indexOfChild(picture) + 1, cardParams);
                applyUnifiedSurface();
                fused = true;
            }
        }
        unifiedCard.setVisibility(View.VISIBLE);
        resize(targetPictureHeight());
    }

    private void unmount() {
        if (!fused) return;
        fused = false;
        clearMaterial(unifiedCard, hostLoader);
        unifiedCard.setBackground(null);

        if (ringing != null) {
            fusedSynergy.remove(ringing);
            if (ringing.getParent() == unifiedCard && ringingOriginalParent != null) {
                int index = ringingOriginalParent.indexOfChild(unifiedCard);
                unifiedCard.removeView(ringing);
                ringingOriginalParent.removeView(unifiedCard);
                if (index >= 0 && index <= ringingOriginalParent.getChildCount()) {
                    ringingOriginalParent.addView(ringing, index, ringingOriginalParams);
                } else {
                    ringingOriginalParent.addView(ringing, ringingOriginalParams);
                }
            } else if (unifiedCard.getParent() instanceof ViewGroup parent) {
                parent.removeView(unifiedCard);
            }
            restoreRingingStyling();
        } else if (unifiedCard.getParent() instanceof ViewGroup parent) {
            parent.removeView(unifiedCard);
        }
        divider.setVisibility(View.GONE);
    }

    private int targetPictureHeight() {
        if (isExpanded()) {
            int shrink = dp(pictureHost, EXPANDED_PICTURE_SHRINK_DP);
            return Math.max(dp(pictureHost, 72), originalHeight - shrink);
        }
        int compact = Math.min(dp(pictureHost, COMPACT_METRICS_DP), Math.round(originalHeight * 0.64f));
        return Math.max(dp(pictureHost, 48), originalHeight - compact);
    }

    private boolean isExpanded() {
        if (expandedCards.containsKey(card)) return true;
        int baseId = card.getResources().getIdentifier("watch_control_card_height", "dimen", MILINK);
        if (baseId == 0) return false;
        int baseHeight = card.getResources().getDimensionPixelSize(baseId);
        int actual = card.getHeight();
        if (actual <= 0 && card.getLayoutParams() != null) actual = card.getLayoutParams().height;
        return actual >= baseHeight + dp(card, EXPAND_DP / 2);
    }

    private void saveRingingStyling() {
        if (ringingCard != null) {
            if (ringingCard.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
                savedCardMarginStart = lp.getMarginStart();
                savedCardMarginEnd = lp.getMarginEnd();
            }
            savedCardRadius = readCardRadius(ringingCard);
        }
        if (ringingContainer != null) {
            savedContainerBg = ringingContainer.getBackground();
            savedContainerOutline = ringingContainer.getOutlineProvider();
            savedContainerClip = ringingContainer.getClipToOutline();
        }
    }

    private void flattenRingingForUnifiedCard() {
        if (ringingCard != null) {
            if (ringingCard.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
                lp.setMarginStart(0);
                lp.setMarginEnd(0);
                ringingCard.setLayoutParams(lp);
            }
            writeCardRadius(ringingCard, 0f);
        }
        if (ringingContainer != null) {
            clearMaterial(ringingContainer, hostLoader);
            ringingContainer.setBackground(null);
            ringingContainer.setOutlineProvider(null);
            ringingContainer.setClipToOutline(false);
        }
    }

    private void restoreRingingStyling() {
        if (ringingCard != null) {
            if (ringingCard.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
                lp.setMarginStart(savedCardMarginStart);
                lp.setMarginEnd(savedCardMarginEnd);
                ringingCard.setLayoutParams(lp);
            }
            if (savedCardRadius >= 0f) writeCardRadius(ringingCard, savedCardRadius);
        }
        if (ringingContainer != null) {
            ringingContainer.setOutlineProvider(savedContainerOutline);
            ringingContainer.setClipToOutline(savedContainerClip);
            ringingContainer.setBackground(savedContainerBg);
            applyMaterial(ringingContainer, MATERIAL_PANEL_IDLE, hostLoader);
        }
    }

    private void applyUnifiedSurface() {
        Drawable hostOptionBg = loadHostDrawable(unifiedCard, "circulate_option_bg");
        if (hostOptionBg != null) {
            unifiedCard.setBackground(hostOptionBg);
        }
        if (!applyMaterial(unifiedCard, MATERIAL_PANEL_IDLE, hostLoader)) {
            GradientDrawable fallback = new GradientDrawable();
            fallback.setColor(dark ? 0x38000000 : 0x10000000);
            fallback.setCornerRadius(cornerRadius);
            unifiedCard.setBackground(fallback);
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
        if (!visible && !fused) return;
        visible = false;
        metrics.removeCallbacks(retry);
        metrics.show(null);
        unmount();
        resize(originalHeight);
    }

    private void resize(int height) {
        ViewGroup.LayoutParams params = picture.getLayoutParams();
        if (params.height != height) {
            params.height = height;
            picture.setLayoutParams(params);
        }
    }

    private void remove() {
        panels.remove(this);
        expandedCards.remove(card);
        picture.removeOnAttachStateChangeListener(this);
        picture.getViewTreeObserver().removeOnPreDrawListener(this);
        if (active) {
            try {
                app.unregisterReceiver(this);
            } catch (IllegalArgumentException ignored) {
            }
            active = false;
        }
        hide();
    }

    static void removeAll() {
        for (BandPanel panel : new ArrayList<>(panels)) panel.remove();
        expandedCards.clear();
        fusedSynergy.clear();
    }

    MetricsView metricsView() {
        return metrics;
    }

    LinearLayout unifiedCard() {
        return unifiedCard;
    }

    private static boolean applyMaterial(View view, int style, ClassLoader loader) {
        if (loader == null) return false;
        try {
            Class<?> utils = loader.loadClass("com.milink.util.MaterialUtils");
            Method apply = utils.getDeclaredMethod("j", View.class, int.class);
            apply.setAccessible(true);
            apply.invoke(null, view, style);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static void clearMaterial(View view, ClassLoader loader) {
        if (loader == null) return;
        try {
            Class<?> utils = loader.loadClass("com.milink.util.MaterialUtils");
            Method clear = utils.getDeclaredMethod("k", View.class);
            clear.setAccessible(true);
            clear.invoke(null, view);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
    }

    private static Drawable loadHostDrawable(View view, String name) {
        int id = view.getResources().getIdentifier(name, "drawable", MILINK);
        if (id == 0) return null;
        try {
            Drawable drawable = view.getContext().getDrawable(id);
            return drawable == null ? null : drawable.mutate();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static float resolveCornerRadius(View host, View cardView) {
        float fromCard = readCardRadius(cardView);
        if (fromCard > 0f) return fromCard;
        int id = host.getResources().getIdentifier("circulate_option_bg_radius", "dimen", MILINK);
        if (id != 0) return host.getResources().getDimension(id);
        return dp(host, 20);
    }

    private static int resolveSideMargin(View host, View cardView) {
        if (cardView != null && cardView.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp
                && lp.getMarginStart() > 0) {
            return lp.getMarginStart();
        }
        int id = host.getResources().getIdentifier("circulate_device_item_margin", "dimen", MILINK);
        if (id != 0) return host.getResources().getDimensionPixelSize(id);
        return dp(host, 16);
    }

    private static float readCardRadius(View cardView) {
        if (cardView == null) return -1f;
        try {
            Object value = cardView.getClass().getMethod("getRadius").invoke(cardView);
            if (value instanceof Float f) return f;
        } catch (ReflectiveOperationException ignored) {
        }
        return -1f;
    }

    private static void writeCardRadius(View cardView, float radius) {
        if (cardView == null) return;
        try {
            cardView.getClass().getMethod("setRadius", float.class).invoke(cardView, radius);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private static int dp(View view, int amount) {
        return Math.round(amount * view.getResources().getDisplayMetrics().density);
    }
}
