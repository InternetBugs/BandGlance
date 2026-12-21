package io.github.internetbugs.bandglance;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.internetbugs.bandglance.Stats.Field.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Built with the host context, so no module resource identifiers go into MiLink. */
final class MetricsView extends LinearLayout {
    private static final int ICON_FLAME = 0;
    private static final int ICON_STEPS = 1;
    private static final int ICON_TIMER = 2;
    private static final int ICON_COUNT = 3;
    private static final int ICON_MOON = 4;

    private final TextView[] readouts = new TextView[3];
    private final ProgressStrip[] bars = new ProgressStrip[3];
    private final TextView countValue;
    private final TextView sleepValue;
    private final int primary;
    private final int titleColor;
    private final int muted;
    private final int track;
    private final Typeface numFace;
    private final Typeface mediumFace;
    private final Typeface regularFace;

    MetricsView(Context context, boolean dark) {
        super(context);
        primary = dark ? 0xf7ffffff : 0xeb16181f;
        titleColor = dark ? 0xd9ffffff : 0xc716181f;
        muted = dark ? 0x82ffffff : 0x7a16181f;
        track = dark ? 0x1fffffff : 0x14000000;
        numFace = pickTypeface("mipro-demibold", "sans-serif-medium");
        mediumFace = pickTypeface("mipro-medium", "sans-serif-medium");
        regularFace = pickTypeface("mipro-regular", "sans-serif");

        setOrientation(VERTICAL);
        setPadding(dp(16), dp(16), dp(16), dp(14));

        goalRow(0, ICON_FLAME, "卡路里", dark ? 0xffff7a50 : 0xffe85626, 0);
        goalRow(1, ICON_STEPS, "步数", dark ? 0xff8fe05e : 0xff4ba329, 12);
        goalRow(2, ICON_TIMER, "活动时长", dark ? 0xff4bd1ff : 0xff0095c8, 12);
        countValue = simpleRow(ICON_COUNT, "活动次数", dark ? 0xfff5c050 : 0xffd48b00, 14);
        sleepValue = simpleRow(ICON_MOON, "昨晚睡眠", dark ? 0xffa89bff : 0xff6e5ce6, 13);

        show(null);
    }

    private void goalRow(int index, int iconKind, String title, int accent, int topGapDp) {
        LinearLayout block = new LinearLayout(getContext());
        block.setOrientation(VERTICAL);
        LayoutParams blockParams = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        if (topGapDp > 0) blockParams.topMargin = dp(topGapDp);
        addView(block, blockParams);

        LinearLayout header = new LinearLayout(getContext());
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        block.addView(header, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        MetricIcon icon = new MetricIcon(getContext(), iconKind, accent);
        LayoutParams iconParams = new LayoutParams(dp(18), dp(18));
        iconParams.setMarginEnd(dp(10));
        header.addView(icon, iconParams);

        TextView label = makeText(title, 14.5f, titleColor, mediumFace);
        header.addView(label, new LayoutParams(0, WRAP_CONTENT, 1));

        TextView readout = makeText("—", 16f, primary, numFace);
        readout.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        readout.setFontFeatureSettings("tnum");
        LayoutParams readoutParams = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        readoutParams.setMarginStart(dp(8));
        header.addView(readout, readoutParams);
        readouts[index] = readout;

        ProgressStrip bar = new ProgressStrip(getContext(), track, accent);
        LayoutParams barParams = new LayoutParams(MATCH_PARENT, dp(4));
        barParams.setMarginStart(dp(28));
        barParams.topMargin = dp(6);
        block.addView(bar, barParams);
        bars[index] = bar;
    }

    private TextView simpleRow(int iconKind, String title, int accent, int topGapDp) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams rowParams = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        rowParams.topMargin = dp(topGapDp);
        addView(row, rowParams);

        MetricIcon icon = new MetricIcon(getContext(), iconKind, accent);
        LayoutParams iconParams = new LayoutParams(dp(18), dp(18));
        iconParams.setMarginEnd(dp(10));
        row.addView(icon, iconParams);

        TextView label = makeText(title, 14.5f, titleColor, mediumFace);
        row.addView(label, new LayoutParams(0, WRAP_CONTENT, 1));

        TextView value = makeText("—", 16f, primary, numFace);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        value.setFontFeatureSettings("tnum");
        LayoutParams valueParams = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        valueParams.setMarginStart(dp(8));
        row.addView(value, valueParams);
        return value;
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
        sb.setSpan(new RelativeSizeSpan(0.76f), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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

    private int dp(int amount) {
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
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        private final Path aux = new Path();
        private final RectF oval = new RectF();

        MetricIcon(Context context, int kind, int color) {
            super(context);
            this.kind = kind;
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
            switch (kind) {
                case ICON_FLAME -> drawFlame(canvas, s);
                case ICON_STEPS -> drawSteps(canvas, s);
                case ICON_TIMER -> drawTimer(canvas, s);
                case ICON_COUNT -> drawCount(canvas, s);
                case ICON_MOON -> drawMoon(canvas, s);
            }
            canvas.restore();
        }

        private void drawFlame(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            shape.reset();
            shape.moveTo(12.8f * s, 2.5f * s);
            shape.cubicTo(12.8f * s, 2.5f * s, 19.2f * s, 7.6f * s, 19.2f * s, 13.8f * s);
            shape.cubicTo(19.2f * s, 18.2f * s, 16.0f * s, 21.2f * s, 12.0f * s, 21.2f * s);
            shape.cubicTo(7.9f * s, 21.2f * s, 4.8f * s, 18.1f * s, 4.8f * s, 13.9f * s);
            shape.cubicTo(4.8f * s, 10.6f * s, 6.7f * s, 8.2f * s, 8.4f * s, 6.9f * s);
            shape.cubicTo(8.1f * s, 9.0f * s, 9.0f * s, 10.3f * s, 10.1f * s, 10.5f * s);
            shape.cubicTo(9.4f * s, 7.5f * s, 10.7f * s, 4.3f * s, 12.8f * s, 2.5f * s);
            shape.close();

            aux.reset();
            aux.moveTo(12.2f * s, 12.2f * s);
            aux.cubicTo(12.2f * s, 12.2f * s, 14.8f * s, 14.4f * s, 14.8f * s, 16.5f * s);
            aux.cubicTo(14.8f * s, 18.1f * s, 13.6f * s, 19.1f * s, 12.0f * s, 19.1f * s);
            aux.cubicTo(10.5f * s, 19.1f * s, 9.4f * s, 18.0f * s, 9.4f * s, 16.5f * s);
            aux.cubicTo(9.4f * s, 14.8f * s, 10.9f * s, 13.4f * s, 12.2f * s, 12.2f * s);
            aux.close();

            shape.op(aux, Path.Op.DIFFERENCE);
            canvas.drawPath(shape, paint);
        }

        private void drawSteps(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            // Left footprint (higher)
            canvas.save();
            canvas.rotate(-12f, 8.0f * s, 9.4f * s);
            oval.set(4.8f * s, 3.2f * s, 10.8f * s, 12.2f * s);
            canvas.drawOval(oval, paint);
            oval.set(6.0f * s, 13.0f * s, 10.3f * s, 17.0f * s);
            canvas.drawOval(oval, paint);
            canvas.restore();
            // Right footprint (lower)
            canvas.save();
            canvas.rotate(12f, 16.0f * s, 14.4f * s);
            oval.set(13.2f * s, 7.8f * s, 19.2f * s, 16.8f * s);
            canvas.drawOval(oval, paint);
            oval.set(13.7f * s, 17.6f * s, 18.0f * s, 21.6f * s);
            canvas.drawOval(oval, paint);
            canvas.restore();
        }

        private void drawTimer(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f * s);
            canvas.drawLine(9.5f * s, 3.0f * s, 14.5f * s, 3.0f * s, paint);
            canvas.drawCircle(12.0f * s, 13.4f * s, 7.6f * s, paint);
            canvas.drawLine(12.0f * s, 9.4f * s, 12.0f * s, 13.4f * s, paint);
            canvas.drawLine(12.0f * s, 13.4f * s, 15.2f * s, 15.2f * s, paint);
        }

        private void drawCount(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            float r = 1.8f * s;
            oval.set(4.0f * s, 12.0f * s, 7.6f * s, 20.5f * s);
            canvas.drawRoundRect(oval, r, r, paint);
            oval.set(10.2f * s, 6.2f * s, 13.8f * s, 20.5f * s);
            canvas.drawRoundRect(oval, r, r, paint);
            oval.set(16.4f * s, 9.4f * s, 20.0f * s, 20.5f * s);
            canvas.drawRoundRect(oval, r, r, paint);
        }

        private void drawMoon(Canvas canvas, float s) {
            paint.setStyle(Paint.Style.FILL);
            shape.reset();
            aux.reset();
            shape.addCircle(12.0f * s, 12.0f * s, 8.4f * s, Path.Direction.CW);
            aux.addCircle(15.7f * s, 9.4f * s, 7.1f * s, Path.Direction.CW);
            shape.op(aux, Path.Op.DIFFERENCE);
            canvas.drawPath(shape, paint);
        }
    }
}
