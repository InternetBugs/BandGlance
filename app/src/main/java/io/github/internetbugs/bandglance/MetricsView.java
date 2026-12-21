package io.github.internetbugs.bandglance;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.internetbugs.bandglance.Stats.Field.*;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Built with the host context, so no module resource identifiers go into MiLink. */
final class MetricsView extends LinearLayout {
    enum Metric {
        CALORIES, STEPS, ACTIVE_MINUTES, ACTIVE_COUNT, SLEEP
    }

    interface Listener {
        void onMetricClick(Metric metric);
    }

    private final LinearLayout[] cards = new LinearLayout[5];
    private final TextView[] readouts = new TextView[3];
    private final ProgressStrip[] bars = new ProgressStrip[3];
    private final TextView countValue;
    private final TextView sleepValue;
    private final int primary;
    private final int titleColor;
    private final int muted;
    private final int track;
    private final boolean dark;
    private final float cornerRadius;
    private final int sideMargin;
    private final int cardHeight;
    private final Typeface numFace;
    private final Typeface mediumFace;
    private final Typeface regularFace;
    private Listener listener;

    MetricsView(Context context, boolean dark) {
        this(context, dark, 20f * context.getResources().getDisplayMetrics().density,
                Math.round(16 * context.getResources().getDisplayMetrics().density),
                Math.round(68 * context.getResources().getDisplayMetrics().density));
    }

    MetricsView(Context context, boolean dark, float cornerRadius, int sideMargin, int cardHeight) {
        super(context);
        this.dark = dark;
        this.cornerRadius = cornerRadius;
        this.sideMargin = sideMargin;
        this.cardHeight = cardHeight;
        primary = dark ? 0xfaffffff : 0xeb16181f;
        titleColor = dark ? 0xf2ffffff : 0xd916181f;
        muted = dark ? 0x94ffffff : 0x8016181f;
        track = dark ? 0x22ffffff : 0x16000000;
        numFace = pickTypeface("mipro-demibold", "sans-serif-medium");
        mediumFace = pickTypeface("mipro-medium", "sans-serif-medium");
        regularFace = pickTypeface("mipro-regular", "sans-serif");

        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);

        goalCard(0, Metric.CALORIES, "卡路里",
                dark ? 0xffff7a50 : 0xffe85626, dark ? 0x2eff7a50 : 0x22e85626, false);
        goalCard(1, Metric.STEPS, "步数",
                dark ? 0xff8fe05e : 0xff4ba329, dark ? 0x2e8fe05e : 0x224ba329, true);
        goalCard(2, Metric.ACTIVE_MINUTES, "活动时长",
                dark ? 0xff4bd1ff : 0xff0095c8, dark ? 0x2e4bd1ff : 0x220095c8, true);
        countValue = simpleCard(3, Metric.ACTIVE_COUNT, "活动次数",
                dark ? 0xfff5c050 : 0xffd48b00, dark ? 0x2ef5c050 : 0x22d48b00);
        sleepValue = simpleCard(4, Metric.SLEEP, "昨晚睡眠",
                dark ? 0xffa89bff : 0xff6e5ce6, dark ? 0x2ea89bff : 0x226e5ce6);

        show(null);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    LinearLayout[] cardViews() {
        return cards;
    }

    private LinearLayout createCard(int index, Metric metric, boolean topGap) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), 0, dp(16), 0);
        card.setClickable(true);
        card.setFocusable(true);
        card.setClipToOutline(true);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadius);
            }
        });

        GradientDrawable fallback = new GradientDrawable();
        fallback.setColor(dark ? 0x38000000 : 0x10000000);
        fallback.setCornerRadius(cornerRadius);
        card.setBackground(fallback);

        GradientDrawable rippleMask = new GradientDrawable();
        rippleMask.setColor(0xffffffff);
        rippleMask.setCornerRadius(cornerRadius);
        card.setForeground(new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x28ffffff : 0x1a000000), null, rippleMask));

        card.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.975f).scaleY(0.975f).setDuration(90).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            }
            return false;
        });
        card.setOnClickListener(v -> {
            if (listener != null) listener.onMetricClick(metric);
        });

        LayoutParams params = new LayoutParams(MATCH_PARENT, cardHeight);
        params.setMarginStart(sideMargin);
        params.setMarginEnd(sideMargin);
        if (topGap) params.topMargin = dp(8);
        addView(card, params);
        cards[index] = card;
        return card;
    }

    private View iconBadge(Metric metric, int accent, int badgeBg) {
        FrameLayout badge = new FrameLayout(getContext());
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(badgeBg);
        badge.setBackground(circle);

        MetricIcon icon = new MetricIcon(getContext(), metric, accent);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER);
        badge.addView(icon, iconLp);

        LayoutParams badgeParams = new LayoutParams(dp(36), dp(36));
        badgeParams.setMarginEnd(dp(12));
        badge.setLayoutParams(badgeParams);
        return badge;
    }

    private void goalCard(int index, Metric metric, String title, int accent, int badgeBg, boolean topGap) {
        LinearLayout card = createCard(index, metric, topGap);
        card.addView(iconBadge(metric, accent, badgeBg));

        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(content, new LayoutParams(0, WRAP_CONTENT, 1));

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(top, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        TextView label = makeText(title, 16f, titleColor, mediumFace);
        top.addView(label, new LayoutParams(0, WRAP_CONTENT, 1));

        TextView readout = makeText("—", 19f, primary, numFace);
        readout.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        readout.setFontFeatureSettings("tnum");
        LayoutParams readoutParams = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        readoutParams.setMarginStart(dp(8));
        top.addView(readout, readoutParams);
        readouts[index] = readout;

        ProgressStrip bar = new ProgressStrip(getContext(), track, accent);
        LayoutParams barParams = new LayoutParams(MATCH_PARENT, dp(4.5f));
        barParams.topMargin = dp(7);
        content.addView(bar, barParams);
        bars[index] = bar;
    }

    private TextView simpleCard(int index, Metric metric, String title, int accent, int badgeBg) {
        LinearLayout card = createCard(index, metric, true);
        card.addView(iconBadge(metric, accent, badgeBg));

        TextView label = makeText(title, 16f, titleColor, mediumFace);
        card.addView(label, new LayoutParams(0, WRAP_CONTENT, 1));

        TextView value = makeText("—", 19f, primary, numFace);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        value.setFontFeatureSettings("tnum");
        LayoutParams valueParams = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        valueParams.setMarginStart(dp(8));
        card.addView(value, valueParams);
        return value;
    }

    void setCardBackground(int index, Drawable drawable) {
        if (index >= 0 && index < cards.length && cards[index] != null) {
            cards[index].setBackground(drawable);
        }
    }

    void resetCardFallback(int index) {
        if (index < 0 || index >= cards.length || cards[index] == null) return;
        GradientDrawable fallback = new GradientDrawable();
        fallback.setColor(dark ? 0x38000000 : 0x10000000);
        fallback.setCornerRadius(cornerRadius);
        cards[index].setBackground(fallback);
    }

    private TextView makeText(String text, float sizeSp, int color, Typeface face) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextColor(color);
        view.setTypeface(face);
        view.setIncludeFontPadding(false);
        view.setMaxLines(1);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        return view;
    }

    private static Typeface pickTypeface(String preferred, String fallback) {
        Typeface face = Typeface.create(preferred, Typeface.NORMAL);
        if (face == null || Typeface.DEFAULT.equals(face)) {
            return Typeface.create(fallback, Typeface.NORMAL);
        }
        return face;
    }

    void show(Stats stats) {
        showGoal(stats, 0, CALORIES, CALORIE_GOAL, "千卡");
        showGoal(stats, 1, STEPS, STEP_GOAL, "步");
        showGoal(stats, 2, MINUTES, MINUTE_GOAL, "分钟");

        int times = stats == null ? -1 : stats.get(COUNT);
        if (times < 0) {
            countValue.setText("—");
        } else {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            appendPrimary(sb, Integer.toString(times));
            appendMuted(sb, " 次");
            countValue.setText(sb);
        }

        int minutes = stats == null ? -1 : stats.get(SLEEP);
        if (minutes < 0) {
            sleepValue.setText("—");
        } else {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            appendPrimary(sb, Integer.toString(minutes / 60));
            appendMuted(sb, "小时");
            appendPrimary(sb, Integer.toString(minutes % 60));
            appendMuted(sb, "分");
            sleepValue.setText(sb);
        }
    }

    private void showGoal(Stats stats, int index, Stats.Field field, Stats.Field goal, String unit) {
        int current = stats == null ? -1 : stats.get(field);
        int target = stats == null ? -1 : stats.get(goal);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        appendPrimary(sb, current < 0 ? "—" : Integer.toString(current));
        if (target > 0) {
            appendMuted(sb, " / " + target + " " + unit);
        } else if (current >= 0) {
            appendMuted(sb, " " + unit);
        }
        readouts[index].setText(sb);
        float ratio = (current > 0 && target > 0) ? Math.min(1f, (float) current / target) : 0f;
        bars[index].setProgress(ratio);
    }

    private void appendPrimary(SpannableStringBuilder sb, String text) {
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new ForegroundColorSpan(primary), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new TypefaceSpan(numFace), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void appendMuted(SpannableStringBuilder sb, String text) {
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new ForegroundColorSpan(muted), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new RelativeSizeSpan(0.73f), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new TypefaceSpan(regularFace), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    CharSequence sleepText() {
        return sleepValue.getText();
    }

    CharSequence countText() {
        return countValue.getText();
    }

    float progress(int index) {
        return bars[index].progress;
    }

    private int dp(float amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }

    private static final class ProgressStrip extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int trackColor;
        private final int fillColor;
        float progress;

        ProgressStrip(Context context, int trackColor, int fillColor) {
            super(context);
            this.trackColor = trackColor;
            this.fillColor = fillColor;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setProgress(float value) {
            float clamped = Math.max(0f, Math.min(1f, value));
            if (clamped != progress) {
                progress = clamped;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h / 2f;
            rect.set(0, 0, w, h);
            paint.setColor(trackColor);
            canvas.drawRoundRect(rect, r, r, paint);
            if (progress > 0f) {
                float fill = Math.max(h, Math.min(w, w * progress));
                rect.set(0, 0, fill, h);
                paint.setColor(fillColor);
                canvas.drawRoundRect(rect, r, r, paint);
            }
        }
    }

    private static final class MetricIcon extends View {
        private final Metric metric;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        private final Path aux = new Path();
        private final RectF oval = new RectF();

        MetricIcon(Context context, Metric metric, int color) {
            super(context);
            this.metric = metric;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            float size = Math.min(getWidth(), getHeight());
            if (size <= 0) return;
            float s = size / 24f;
            canvas.save();
            canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            switch (metric) {
                case CALORIES -> drawFlame(canvas, s);
                case STEPS -> drawSteps(canvas, s);
                case ACTIVE_MINUTES -> drawTimer(canvas, s);
                case ACTIVE_COUNT -> drawCount(canvas, s);
                case SLEEP -> drawMoon(canvas, s);
            }
            canvas.restore();
        }

        private void drawFlame(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            shape.reset();
            shape.moveTo(12.8f * s, 2.2f * s);
            shape.cubicTo(12.8f * s, 2.2f * s, 19.6f * s, 7.5f * s, 19.6f * s, 13.9f * s);
            shape.cubicTo(19.6f * s, 18.4f * s, 16.2f * s, 21.5f * s, 12.0f * s, 21.5f * s);
            shape.cubicTo(7.7f * s, 21.5f * s, 4.4f * s, 18.3f * s, 4.4f * s, 14.0f * s);
            shape.cubicTo(4.4f * s, 10.5f * s, 6.4f * s, 8.0f * s, 8.2f * s, 6.7f * s);
            shape.cubicTo(7.9f * s, 8.9f * s, 8.9f * s, 10.2f * s, 10.0f * s, 10.5f * s);
            shape.cubicTo(9.3f * s, 7.3f * s, 10.6f * s, 4.1f * s, 12.8f * s, 2.2f * s);
            shape.close();

            aux.reset();
            aux.moveTo(12.2f * s, 12.2f * s);
            aux.cubicTo(12.2f * s, 12.2f * s, 14.9f * s, 14.4f * s, 14.9f * s, 16.6f * s);
            aux.cubicTo(14.9f * s, 18.2f * s, 13.7f * s, 19.3f * s, 12.0f * s, 19.3f * s);
            aux.cubicTo(10.4f * s, 19.3f * s, 9.3f * s, 18.1f * s, 9.3f * s, 16.6f * s);
            aux.cubicTo(9.3f * s, 14.8f * s, 10.9f * s, 13.4f * s, 12.2f * s, 12.2f * s);
            aux.close();

            shape.op(aux, Path.Op.DIFFERENCE);
            canvas.drawPath(shape, paint);
        }

        private void drawSteps(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            canvas.save();
            canvas.rotate(-12f, 8.0f * s, 9.4f * s);
            oval.set(4.6f * s, 3.0f * s, 10.8f * s, 12.2f * s);
            canvas.drawOval(oval, paint);
            oval.set(5.9f * s, 13.1f * s, 10.3f * s, 17.2f * s);
            canvas.drawOval(oval, paint);
            canvas.restore();
            canvas.save();
            canvas.rotate(12f, 16.0f * s, 14.4f * s);
            oval.set(13.2f * s, 7.6f * s, 19.4f * s, 16.8f * s);
            canvas.drawOval(oval, paint);
            oval.set(13.7f * s, 17.7f * s, 18.1f * s, 21.8f * s);
            canvas.drawOval(oval, paint);
            canvas.restore();
        }

        private void drawTimer(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.3f * s);
            canvas.drawLine(9.2f * s, 2.8f * s, 14.8f * s, 2.8f * s, paint);
            canvas.drawCircle(12.0f * s, 13.5f * s, 7.8f * s, paint);
            canvas.drawLine(12.0f * s, 9.3f * s, 12.0f * s, 13.5f * s, paint);
            canvas.drawLine(12.0f * s, 13.5f * s, 15.3f * s, 15.4f * s, paint);
        }

        private void drawCount(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            float r = 1.9f * s;
            oval.set(3.8f * s, 11.8f * s, 7.6f * s, 20.8f * s);
            canvas.drawRoundRect(oval, r, r, paint);
            oval.set(10.1f * s, 5.6f * s, 13.9f * s, 20.8f * s);
            canvas.drawRoundRect(oval, r, r, paint);
            oval.set(16.4f * s, 9.0f * s, 20.2f * s, 20.8f * s);
            canvas.drawRoundRect(oval, r, r, paint);
        }

        private void drawMoon(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            shape.reset();
            aux.reset();
            shape.addCircle(12.0f * s, 12.0f * s, 8.8f * s, Path.Direction.CW);
            aux.addCircle(15.9f * s, 9.3f * s, 7.4f * s, Path.Direction.CW);
            shape.op(aux, Path.Op.DIFFERENCE);
            canvas.drawPath(shape, paint);
        }
    }
}
