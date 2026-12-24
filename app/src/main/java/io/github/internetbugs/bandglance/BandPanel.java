package io.github.internetbugs.bandglance;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.internetbugs.bandglance.GlanceChannel.*;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

final class BandPanel extends BroadcastReceiver implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener, MetricsView.Listener {
    private static final int MATERIAL_PANEL_IDLE = 2;
    private static final int EXPAND_DP = 276;
    private static final int CARD_GAP_DP = 8;
    private static final int EXPANDED_PICTURE_SHRINK_DP = 104;
    private static final int COMPACT_PICTURE_SHRINK_DP = 116;
    private static final String MAIN_CARD_VIEW = "com.miui.circulate.world.sticker.MainCardView";

    static final String QUERY_BANDGLANCE = "bandglance";
    static final String TARGET_ACTIVE_MINUTES = "active_minutes";

    private static final Set<BandPanel> panels = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ViewGroup, Integer> expandedCards = new WeakHashMap<>();
    private static final Map<ViewGroup, Integer> baseHeights = new WeakHashMap<>();

    private final ViewGroup card;
    private final ImageView picture;
    private final LinearLayout pictureHost;
    private final ViewGroup ringing;
    private final ClassLoader hostLoader;
    private final MetricsView metrics;
    private final int cardHeight;
    private final int originalHeight;
    private final int originalRingingTopMargin;
    private final boolean shrinksPicture;
    private final Context app;

    private boolean active;
    private boolean visible;
    private boolean mounted;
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
                    || image.getLayoutParams() == null || image.getLayoutParams().height <= 0) return;
            View ringingView = find(card, "ringing_view");
            ViewGroup ringingGroup = ringingView instanceof ViewGroup group ? group : null;
            if (!canMount(host, ringingGroup)) return;
            new BandPanel(card, picture, host, ringingGroup, hostLoader);
        } catch (RuntimeException | LinkageError error) {
            Log.w(TAG, "Card binding failed", error);
        }
    }

    private static boolean canMount(LinearLayout pictureHost, ViewGroup ringing) {
        if (ringing != null && ringing.getParent() instanceof LinearLayout contentRoot
                && contentRoot.getOrientation() == LinearLayout.VERTICAL) {
            return true;
        }
        if (pictureHost.getOrientation() == LinearLayout.VERTICAL) return true;
        return pictureHost.getParent() instanceof LinearLayout outer
                && outer.getOrientation() == LinearLayout.VERTICAL;
    }

    static int expandHeight(ViewGroup card, int baseHeight) {
        try {
            if (baseHeight > 0) baseHeights.put(card, baseHeight);
            boolean portrait = card.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
            if (portrait && isBand(card) && unlocked(card.getContext())) {
                int extra = extraHeight(card);
                expandedCards.put(card, extra);
                return baseHeight + extra;
            }
            expandedCards.remove(card);
        } catch (RuntimeException | LinkageError error) {
            Log.w(TAG, "Height expansion skipped", error);
        }
        return baseHeight;
    }

    static int extraHeight(ViewGroup card) {
        View image = find(card, "device_item");
        if (image instanceof ImageView && image.getParent() instanceof LinearLayout host
                && host.getOrientation() != LinearLayout.VERTICAL) {
            // MiLink 17.x uses a compact 70dp horizontal header row, so the icon is not shrunk.
            View ringing = find(card, "ringing_view");
            View ringingCard = ringing == null ? null : find(ringing, "item_cardview");
            int itemHeight = resolveCardHeight(card, ringingCard);
            return 5 * itemHeight + 5 * dp(card, CARD_GAP_DP);
        }
        return dp(card, EXPAND_DP);
    }

    static Intent detailIntent(MetricsView.Metric metric) {
        String uri = switch (metric) {
            case CALORIES -> "mi.fitness://localhost/d?action=CALORIES";
            case STEPS -> "mi.fitness://localhost/d?action=STEPS";
            case ACTIVE_MINUTES -> "mi.fitness://localhost/d?action=rainbow&"
                    + QUERY_BANDGLANCE + "=" + TARGET_ACTIVE_MINUTES;
            case ACTIVE_COUNT -> "mi.fitness://localhost/d?action=STAND_HOME";
            case SLEEP -> "mi.fitness://localhost/d?action=SLEEP_HOME";
        };
        return new Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                .setPackage(HEALTH)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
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
        this.hostLoader = hostLoader;
        this.app = pictureHost.getContext().getApplicationContext();
        this.originalHeight = picture.getLayoutParams().height;
        this.shrinksPicture = pictureHost.getOrientation() == LinearLayout.VERTICAL;
        this.originalRingingTopMargin = ringing != null
                && ringing.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp ? lp.topMargin : 0;

        TextView name = (TextView) find(card, "device_name");
        boolean dark = name == null || android.graphics.Color.valueOf(name.getCurrentTextColor()).luminance() > 0.45;
        View ringingCard = ringing == null ? null : find(ringing, "item_cardview");
        float cornerRadius = resolveCornerRadius(pictureHost, ringingCard);
        int sideMargin = resolveSideMargin(pictureHost, ringingCard);
        this.cardHeight = resolveCardHeight(pictureHost, ringingCard);

        this.metrics = new MetricsView(pictureHost.getContext(), dark, cornerRadius, sideMargin, this.cardHeight);
        this.metrics.setListener(this);

        panels.add(this);
        picture.addOnAttachStateChangeListener(this);
        if (picture.isAttachedToWindow()) onViewAttachedToWindow(picture);
    }

    @Override public void onMetricClick(MetricsView.Metric metric) {
        if (!active || !visible || !unlocked(app)) return;
        try {
            Intent intent = detailIntent(metric);
            pictureHost.getContext().startActivity(intent);
            dismissControlPanel();
            Log.d(TAG, "Opened Mi Fitness page: " + metric);
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot open Mi Fitness page: " + metric, error);
        }
    }

    private void dismissControlPanel() {
        if (hostLoader != null) {
            try {
                Class<?> hostClass = hostLoader.loadClass("com.milink.cardframelibrary.host.MLCardManagerHost");
                Field singleton = hostClass.getDeclaredField("i");
                singleton.setAccessible(true);
                Object instance = singleton.get(null);
                if (instance != null) {
                    Method collapse = hostClass.getDeclaredMethod("e0");
                    collapse.setAccessible(true);
                    collapse.invoke(instance);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            }
        }
        closeCard(findMainCard(card));
    }

    static Object findMainCard(ViewGroup card) {
        if (card == null) return null;
        for (Field field : card.getClass().getDeclaredFields()) {
            if (MAIN_CARD_VIEW.equals(field.getType().getName())) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(card);
                    if (value != null) return value;
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                }
            }
        }
        for (ViewParent parent = card.getParent(); parent != null; parent = parent.getParent()) {
            if (MAIN_CARD_VIEW.equals(parent.getClass().getName())) return parent;
        }
        try {
            Field mainCardField = card.getClass().getDeclaredField("A");
            if (!Iterable.class.isAssignableFrom(mainCardField.getType())
                    && !Map.class.isAssignableFrom(mainCardField.getType())) {
                mainCardField.setAccessible(true);
                return mainCardField.get(card);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return null;
    }

    static boolean closeCard(Object mainCard) {
        if (mainCard == null) return false;
        try {
            Method close = mainCard.getClass().getDeclaredMethod("p");
            close.setAccessible(true);
            close.invoke(mainCard);
            return true;
        } catch (NoSuchMethodException ignored) {
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
        try {
            // MiLink 17.x MainCardView.p(true) dismisses the card and collapses the status bar panel.
            Method close = mainCard.getClass().getDeclaredMethod("p", boolean.class);
            close.setAccessible(true);
            close.invoke(mainCard, true);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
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
        if (!mounted) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            params.bottomMargin = dp(pictureHost, CARD_GAP_DP);
            if (ringing != null && ringing.getParent() instanceof LinearLayout contentRoot
                    && contentRoot.getOrientation() == LinearLayout.VERTICAL) {
                params.topMargin = originalRingingTopMargin;
                int index = contentRoot.indexOfChild(ringing);
                contentRoot.addView(metrics, index, params);
            } else if (pictureHost.getOrientation() == LinearLayout.VERTICAL) {
                pictureHost.addView(metrics, pictureHost.indexOfChild(picture) + 1, params);
            } else if (pictureHost.getParent() instanceof LinearLayout outer
                    && outer.getOrientation() == LinearLayout.VERTICAL) {
                outer.addView(metrics, outer.indexOfChild(pictureHost) + 1, params);
            } else {
                return;
            }
            mounted = true;
        }
        setRingingTopMargin(0);
        metrics.setVisibility(View.VISIBLE);
        syncCardHeight(true);
        applyCardMaterials();
        resize(targetPictureHeight());
    }

    private void unmount() {
        if (!mounted) return;
        mounted = false;
        clearCardMaterials();
        if (metrics.getParent() instanceof ViewGroup parent) parent.removeView(metrics);
    }

    private void applyCardMaterials() {
        LinearLayout[] items = metrics.cardViews();
        for (int i = 0; i < items.length; i++) {
            LinearLayout item = items[i];
            if (item == null) continue;
            Drawable hostBg = loadHostDrawable(item, "circulate_option_bg");
            if (hostBg != null) metrics.setCardBackground(i, hostBg);
            if (!applyMaterial(item, MATERIAL_PANEL_IDLE, hostLoader) && hostBg == null) {
                metrics.resetCardFallback(i);
            }
        }
    }

    private void clearCardMaterials() {
        LinearLayout[] items = metrics.cardViews();
        for (int i = 0; i < items.length; i++) {
            LinearLayout item = items[i];
            if (item == null) continue;
            clearMaterial(item, hostLoader);
            metrics.resetCardFallback(i);
        }
    }

    private int targetPictureHeight() {
        if (!shrinksPicture) return originalHeight;
        if (isExpanded()) {
            int shrink = dp(pictureHost, EXPANDED_PICTURE_SHRINK_DP);
            return Math.max(dp(pictureHost, 64), originalHeight - shrink);
        }
        int compact = Math.min(dp(pictureHost, COMPACT_PICTURE_SHRINK_DP), Math.round(originalHeight * 0.64f));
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
        metrics.show(null);
        clearCardMaterials();
        metrics.setVisibility(View.GONE);
        setRingingTopMargin(originalRingingTopMargin);
        resize(originalHeight);
        syncCardHeight(false);
    }

    private void setRingingTopMargin(int margin) {
        if (ringing == null || originalRingingTopMargin <= 0) return;
        if (ringing.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params
                && params.topMargin != margin) {
            params.topMargin = margin;
            ringing.setLayoutParams(params);
        }
    }

    private int panelExtraHeight() {
        if (!shrinksPicture) {
            return 5 * cardHeight + 5 * dp(pictureHost, CARD_GAP_DP);
        }
        return dp(card, EXPAND_DP);
    }

    private void syncCardHeight(boolean expand) {
        if (card == pictureHost) return;
        ViewGroup.LayoutParams params = card.getLayoutParams();
        if (params == null || params.height <= 0) return;
        Integer base = baseHeights.get(card);
        if (base == null) {
            int baseId = card.getResources().getIdentifier("watch_control_card_height", "dimen", MILINK);
            if (baseId != 0) {
                base = card.getResources().getDimensionPixelSize(baseId);
            } else if (!expandedCards.containsKey(card)) {
                base = params.height;
            }
            if (base == null || base <= 0) return;
            baseHeights.put(card, base);
        }
        if (expand) {
            int extra = panelExtraHeight();
            expandedCards.put(card, extra);
            int target = base + extra;
            if (params.height != target) {
                params.height = target;
                card.setLayoutParams(params);
            }
        } else {
            expandedCards.remove(card);
            if (params.height != base) {
                params.height = base;
                card.setLayoutParams(params);
            }
        }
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
        setRingingTopMargin(originalRingingTopMargin);
        syncCardHeight(false);
        expandedCards.remove(card);
        unmount();
    }

    static void removeAll() {
        for (BandPanel panel : new ArrayList<>(panels)) panel.remove();
        expandedCards.clear();
        baseHeights.clear();
    }

    MetricsView metricsView() {
        return metrics;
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
        if (cardView != null) {
            try {
                Object value = cardView.getClass().getMethod("getRadius").invoke(cardView);
                if (value instanceof Float f && f > 0f) return f;
            } catch (ReflectiveOperationException ignored) {
            }
        }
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

    private static int resolveCardHeight(View host, View cardView) {
        if (cardView != null && cardView.getLayoutParams() != null && cardView.getLayoutParams().height > 0) {
            return cardView.getLayoutParams().height;
        }
        int id = host.getResources().getIdentifier("circulate_device_item_height", "dimen", MILINK);
        if (id != 0) return host.getResources().getDimensionPixelSize(id);
        return dp(host, 68);
    }

    private static int dp(View view, int amount) {
        return Math.round(amount * view.getResources().getDisplayMetrics().density);
    }
}
