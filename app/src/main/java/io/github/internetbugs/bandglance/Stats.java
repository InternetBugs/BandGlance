package io.github.internetbugs.bandglance;

import android.os.Bundle;

import java.time.LocalDate;
import java.util.EnumMap;

final class Stats {
    enum Field {
        CALORIES, CALORIE_GOAL, STEPS, STEP_GOAL, MINUTES, MINUTE_GOAL, COUNT, SLEEP
    }

    final LocalDate day;
    private final EnumMap<Field, Integer> values = new EnumMap<>(Field.class);

    Stats(LocalDate day) {
        this.day = day;
    }

    void put(Field field, int value) {
        if (value >= 0) values.put(field, value);
    }

    int get(Field field) {
        return values.getOrDefault(field, -1);
    }

    void overlay(Stats other) {
        if (day.equals(other.day)) values.putAll(other.values);
    }

    Bundle pack() {
        Bundle data = new Bundle();
        data.putLong("day", day.toEpochDay());
        values.forEach((key, value) -> data.putInt(key.name(), value));
        return data;
    }

    static Stats today(Bundle data) {
        Stats stats = new Stats(LocalDate.now());
        if (data != null && data.getLong("day", -1) == stats.day.toEpochDay()) {
            for (Field field : Field.values()) stats.put(field, data.getInt(field.name(), -1));
        }
        return stats;
    }
}
