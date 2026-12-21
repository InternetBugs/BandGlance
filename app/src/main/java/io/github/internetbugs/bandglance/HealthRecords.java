package io.github.internetbugs.bandglance;

import static io.github.internetbugs.bandglance.Stats.Field.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

final class HealthRecords {
    static void activity(Stats stats, JSONObject row) {
        stats.put(CALORIES, number(row, "calories", "calories_total"));
        stats.put(CALORIE_GOAL, number(row, "calories_goal", "caloriesGoal"));
        stats.put(STEPS, number(row, "steps"));
        stats.put(STEP_GOAL, number(row, "steps_goal", "stepsGoal"));
        stats.put(MINUTES, number(row, "active_minutes", "activeMinutes", "intensity_time"));
        stats.put(MINUTE_GOAL, number(row, "intensity_goal", "active_minutes_goal"));
        stats.put(COUNT, number(row, "active_times", "stand_hours", "standHours"));

        JSONArray goals = row.optJSONArray("goal_items");
        for (int i = 0; goals != null && i < goals.length(); i++) {
            JSONObject goal = goals.optJSONObject(i);
            if (goal == null) continue;
            int current = goal.optInt("achieved_value", -1);
            int target = goal.optInt("target_value", -1);
            switch (goal.optInt("field")) {
                case 1 -> {
                    stats.put(STEPS, current);
                    stats.put(STEP_GOAL, target);
                }
                case 2 -> {
                    stats.put(CALORIES, current);
                    stats.put(CALORIE_GOAL, target);
                }
                case 3 -> stats.put(COUNT, current);
                case 4 -> {
                    stats.put(MINUTES, current);
                    stats.put(MINUTE_GOAL, target);
                }
            }
        }
        JSONObject standGoal = row.optJSONObject("stand_goal");
        if (standGoal != null) stats.put(COUNT, standGoal.optInt("achieved_value", -1));
    }

    static int number(JSONObject row, String... keys) {
        for (String key : keys) {
            int value = row.optInt(key, -1);
            if (value >= 0) return value;
        }
        return -1;
    }

    static long millis(long time) {
        return time < 100_000_000_000L ? time * 1000 : time;
    }

    static int nightMinutes(LocalDate day, ZoneId zone, long start, long end, JSONObject row) {
        long startMs = millis(row.optLong("bedtime", start));
        long endMs = millis(row.optLong("wake_up_time", end));
        ZonedDateTime bedtime = Instant.ofEpochMilli(startMs).atZone(zone);
        long span = (endMs - startMs) / 60_000;
        if (!Instant.ofEpochMilli(endMs).atZone(zone).toLocalDate().equals(day)
                || span <= 0 || span > 1440 || row.optBoolean("is_uncomplete")
                || row.optBoolean("is_nap") || row.optInt("is_nap") == 1) {
            return -1;
        }
        if (bedtime.toLocalDate().equals(day) && bedtime.getHour() >= 9) {
            return -1;
        }
        // Mi Fitness 3.62 uses duration for sleep minutes. sleep_duration means time to fall asleep.
        int minutes = number(row, "duration", "sleepDuration");
        if (minutes > span + 1 && minutes >= 180 * 60) minutes /= 60;
        if (minutes <= 0) {
            int deep = number(row, "sleep_deep_duration", "deep_sleep_time", "deepSleepTime");
            int light = number(row, "sleep_light_duration", "shallow_sleep_time", "shallowSleepTime");
            int rem = number(row, "sleep_rem_duration", "rem_time", "remTime");
            if (deep < 0 || light < 0) return -1;
            minutes = deep + light + Math.max(0, rem);
        }
        return minutes >= 180 && minutes <= span + 1 ? minutes : -1;
    }
}
