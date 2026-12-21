package io.github.internetbugs.bandglance;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static io.github.internetbugs.bandglance.Stats.Field.*;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Built with the host context, so no module resource identifiers go into MiLink. */
final class MetricsView extends LinearLayout {
    private final TextView[] values = new TextView[3];
    private final TextView[] goals = new TextView[3];
    private final TextView count;
    private final TextView sleep;
    private final int primary;
    private final int secondary;

    MetricsView(Context context, boolean dark) {
        super(context);
        primary = dark ? 0xfffafafa : 0xff1b1d23;
        secondary = dark ? 0xd9ffffff : 0xc51b1d23;
        setOrientation(VERTICAL);
        setPadding(dp(14), dp(2), dp(14), dp(10));
        LinearLayout row = new LinearLayout(context);
        addView(row, new LayoutParams(MATCH_PARENT, 0, 3));
        metric(row, 0, "卡路里", dark ? 0xffff8051 : 0xffe55520);
        metric(row, 1, "步数", dark ? 0xff98df65 : 0xff4a9f28);
        metric(row, 2, "活动时长", dark ? 0xff57d9ff : 0xff0095c6);

        LinearLayout bottom = new LinearLayout(context);
        bottom.setGravity(Gravity.CENTER);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(dark ? 0x19ffffff : 0x0f000000);
        pill.setCornerRadius(dp(14));
        bottom.setBackground(pill);
        LayoutParams params = new LayoutParams(MATCH_PARENT, 0, 1.35f);
        params.topMargin = dp(6);
        addView(bottom, params);
        count = text(bottom, 12, primary, false, 0.87f);
        android.view.View divider = new android.view.View(context);
        divider.setBackgroundColor(dark ? 0x38ffffff : 0x23000000);
        bottom.addView(divider, new LayoutParams(dp(1), dp(12)));
        sleep = text(bottom, 12, primary, false, 1.18f);
        show(null);
    }

    private void metric(LinearLayout row, int index, String label, int color) {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        row.addView(column, new LayoutParams(0, MATCH_PARENT, 1));
        LinearLayout title = new LinearLayout(getContext());
        title.setGravity(Gravity.CENTER);
        column.addView(title, new LayoutParams(MATCH_PARENT, 0, 1));
        android.view.View dot = new android.view.View(getContext());
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        dot.setBackground(circle);
        LayoutParams dotSize = new LayoutParams(dp(6), dp(6));
        dotSize.setMarginEnd(dp(4));
        title.addView(dot, dotSize);
        TextView name = text(title, 12, secondary, false, 0);
        name.setText(label);
        values[index] = text(column, 22, primary, true, 1.48f);
        goals[index] = text(column, 11, secondary, false, 1);
    }

    private TextView text(LinearLayout parent, int size, int color, boolean bold, float weight) {
        TextView view = new TextView(getContext());
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setMaxLines(1);
        view.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        if (weight > 0) {
            view.setAutoSizeTextTypeUniformWithConfiguration(8, size, 1, TypedValue.COMPLEX_UNIT_SP);
            boolean vertical = parent.getOrientation() == VERTICAL;
            parent.addView(view, new LayoutParams(vertical ? MATCH_PARENT : 0, vertical ? 0 : MATCH_PARENT, weight));
        } else {
            parent.addView(view, new LayoutParams(LayoutParams.WRAP_CONTENT, MATCH_PARENT));
        }
        return view;
    }

    void show(Stats stats) {
        showMetric(stats, 0, CALORIES, CALORIE_GOAL, "千卡");
        showMetric(stats, 1, STEPS, STEP_GOAL, "步");
        showMetric(stats, 2, MINUTES, MINUTE_GOAL, "分钟");
        int times = stats == null ? -1 : stats.get(COUNT);
        int minutes = stats == null ? -1 : stats.get(SLEEP);
        count.setText("活动次数  " + (times < 0 ? "—" : times + " 次"));
        sleep.setText("昨晚睡眠  " + (minutes < 0 ? "—" : minutes / 60 + "小时" + minutes % 60 + "分"));
    }

    private void showMetric(Stats stats, int index, Stats.Field field, Stats.Field goal, String unit) {
        int current = stats == null ? -1 : stats.get(field);
        int target = stats == null ? -1 : stats.get(goal);
        values[index].setText(current < 0 ? "—" : Integer.toString(current));
        goals[index].setText(target > 0 ? "/ " + target + " " + unit : unit);
    }

    private int dp(int amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }
}
