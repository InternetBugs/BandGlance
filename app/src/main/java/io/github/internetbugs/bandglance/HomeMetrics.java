package io.github.internetbugs.bandglance;

import static io.github.internetbugs.bandglance.Stats.Field.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read only the activity rows rendered by Mi Fitness. Never send raw view text. */
final class HomeMetrics {
    private static final Pattern PAIR = Pattern.compile("(\\d{1,7})\\s*/\\s*(\\d{1,7})(?!\\d)");
    private static final Pattern COUNT_ROW = Pattern.compile("活动次数\\s*[:：]?\\s*(\\d{1,2})\\s*次");
    private static final Pattern KILOCALORIES = labeled("卡路里|活动卡路里|消耗热量");
    private static final Pattern STEP_COUNT = labeled("步数");
    private static final Pattern ACTIVE_TIME = labeled("活动时长|中高强度活动时长");

    private static Pattern labeled(String labels) {
        return Pattern.compile("(?:" + labels + ")\\s*[:：]?\\s*(\\d{1,7})(?!\\d)(?:\\s*/\\s*(\\d{1,7}))?");
    }

    static Stats read(View root, boolean widget) {
        StringBuilder rows = new StringBuilder();
        collect(root, rows);
        return parse(rows.toString(), widget);
    }

    private static void collect(View view, StringBuilder rows) {
        if (view.getVisibility() != View.VISIBLE || rows.length() > 4096) return;
        if (view instanceof TextView text) {
            CharSequence value = text.getText();
            if (value != null && value.length() <= 80) rows.append(value).append(' ');
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), rows);
        }
    }

    static Stats parse(String rows, boolean widget) {
        String text = rows.replace(",", "").replace("，", "").replace('／', '/');
        if (!widget && !(text.contains("卡路里") && text.contains("步数") && text.contains("活动时长"))) {
            return null;
        }
        Stats stats = new Stats(LocalDate.now());
        readMetric(stats, text, KILOCALORIES, CALORIES, CALORIE_GOAL);
        readMetric(stats, text, STEP_COUNT, STEPS, STEP_GOAL);
        readMetric(stats, text, ACTIVE_TIME, MINUTES, MINUTE_GOAL);
        Matcher count = COUNT_ROW.matcher(text);
        if (count.find()) stats.put(COUNT, Integer.parseInt(count.group(1)));

        // Some widgets contain three unlabelled ratios, in ring order.
        Matcher pairs = PAIR.matcher(text);
        int[][] values = new int[3][2];
        int size = 0;
        while (size < 3 && pairs.find()) {
            values[size][0] = Integer.parseInt(pairs.group(1));
            values[size][1] = Integer.parseInt(pairs.group(2));
            size++;
        }
        if (size == 3 && !pairs.find() && values[2][1] <= 1440 && values[2][0] <= 1440) {
            fillPair(stats, CALORIES, CALORIE_GOAL, values[0]);
            fillPair(stats, STEPS, STEP_GOAL, values[1]);
            fillPair(stats, MINUTES, MINUTE_GOAL, values[2]);
        }
        return stats.get(STEPS) >= 0 && stats.get(CALORIES) >= 0 && stats.get(MINUTES) >= 0
                ? stats : null;
    }

    private static void readMetric(Stats stats, String text, Pattern pattern,
                                   Stats.Field current, Stats.Field goal) {
        Matcher found = pattern.matcher(text);
        if (!found.find()) return;
        stats.put(current, Integer.parseInt(found.group(1)));
        if (found.group(2) != null) stats.put(goal, Integer.parseInt(found.group(2)));
    }

    private static void fillPair(Stats stats, Stats.Field current, Stats.Field goal, int[] values) {
        if (stats.get(current) < 0) {
            stats.put(current, values[0]);
            stats.put(goal, values[1]);
        }
    }
}
