package io.github.internetbugs.bandglance;

import static io.github.internetbugs.bandglance.Stats.Field.*;
import static org.junit.Assert.*;

import android.database.sqlite.SQLiteDatabase;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class HealthDataTest {
    private final ZoneId zone = ZoneId.of("Asia/Taipei");
    private final LocalDate day = LocalDate.of(2026, 12, 21);
    private final long midnight = day.atStartOfDay(zone).toEpochSecond();

    @Test public void homeKeepsPersonalGoalsAndSeparatesActivityCount() {
        Stats s = HomeMetrics.parse("健康 卡路里 286 /500千卡 步数 2,629 /6000步 活动时长 14 /30分钟 活动次数 4 次 今日健康", false);
        assertEquals(286, s.get(CALORIES));
        assertEquals(500, s.get(CALORIE_GOAL));
        assertEquals(2629, s.get(STEPS));
        assertEquals(6000, s.get(STEP_GOAL));
        assertEquals(14, s.get(MINUTES));
        assertEquals(30, s.get(MINUTE_GOAL));
        assertEquals(4, s.get(COUNT));
        assertEquals(-1, s.get(SLEEP));
    }

    @Test public void widgetAndEmptyGoals() {
        assertNull(HomeMetrics.parse("首页 2026/12/21 睡眠 8小时", false));
        assertNull(HomeMetrics.parse("2026/12/21", true));
        Stats widget = HomeMetrics.parse("7 /500 180/8000 0 /40", true);
        assertEquals(0, widget.get(MINUTES));
        assertEquals(8000, widget.get(STEP_GOAL));
        Stats partial = HomeMetrics.parse("卡路里 0 步数 0 活动时长 0", false);
        assertEquals(0, partial.get(STEPS));
        assertEquals(-1, partial.get(STEP_GOAL));
    }

    @Test public void longSleepUsesWakeDateAndExcludesNaps() throws Exception {
        long bedtime = midnight - 3600;
        long wake = midnight + 7 * 3600;
        JSONObject row = new JSONObject().put("sleep_duration", 11).put("duration", 452);
        assertEquals(452, HealthRecords.nightMinutes(day, zone, bedtime, wake, row));
        assertEquals(452, HealthRecords.nightMinutes(day, zone, bedtime * 1000, wake * 1000,
                new JSONObject().put("duration", 452 * 60)));
        assertEquals(-1, HealthRecords.nightMinutes(day.plusDays(1), zone, bedtime, wake, row));
        assertEquals(-1, HealthRecords.nightMinutes(day, zone, midnight + 12 * 3600, midnight + 16 * 3600,
                new JSONObject().put("duration", 225)));
        assertEquals(-1, HealthRecords.nightMinutes(day, zone, bedtime, wake, row.put("is_nap", true)));
    }

    @Test public void miFitness362UsesRingTypeAndActualWakeTime() {
        try (SQLiteDatabase db = SQLiteDatabase.create(null)) {
            db.execSQL("CREATE TABLE rainbow (timeInZero INTEGER PRIMARY KEY, value TEXT)");
            db.execSQL("INSERT INTO rainbow VALUES (?,?)", new Object[]{day.toEpochDay() * 86400, """
                    {"goal_items":[{"field":2,"achieved_value":286,"target_value":500},
                      {"field":4,"achieved_value":14,"target_value":30},
                      {"field":1,"achieved_value":2629,"target_value":6000}],
                     "stand_goal":{"field":3,"achieved_value":4,"target_value":12}}
                    """});
            db.execSQL("CREATE TABLE sleep_segment (time INTEGER, endTime INTEGER, isDeleted INTEGER, isComplete INTEGER, value TEXT)");
            long wake = midnight + 7 * 3600;
            db.execSQL("INSERT INTO sleep_segment VALUES (?,?,0,1,?)", new Object[]{wake, wake + 60,
                    "{\"bedtime\":" + (midnight - 3600) + ",\"wake_up_time\":" + wake
                            + ",\"duration\":452,\"sleep_duration\":12}"});
            Stats stats = new Stats(day);
            FitnessDatabase.readTables(db, stats, zone);
            assertEquals(2629, stats.get(STEPS));
            assertEquals(6000, stats.get(STEP_GOAL));
            assertEquals(500, stats.get(CALORIE_GOAL));
            assertEquals(14, stats.get(MINUTES));
            assertEquals(4, stats.get(COUNT));
            assertEquals(452, stats.get(SLEEP));
        }
    }

    @Test public void readOnlySummaryAndSegmentsIgnoreOldOrIncompleteRecords() {
        try (SQLiteDatabase db = SQLiteDatabase.create(null)) {
            db.execSQL("CREATE TABLE daily_report (dataType TEXT, timeInZero INTEGER, value TEXT)");
            db.execSQL("CREATE TABLE sleep_segment (time INTEGER, endTime INTEGER, isDeleted INTEGER, isComplete INTEGER, value TEXT)");
            db.execSQL("CREATE TABLE stand_record (time INTEGER, isDeleted INTEGER)");
            String add = "INSERT INTO daily_report VALUES ('activity', ?, ?)";
            db.execSQL(add, new Object[]{midnight - 86400, "{\"steps\":7999}"});
            Stats s = new Stats(day);
            FitnessDatabase.readTables(db, s, zone);
            assertEquals(-1, s.get(STEPS));
            db.execSQL(add, new Object[]{day.atStartOfDay(ZoneOffset.UTC).toEpochSecond(),
                    "{\"steps\":187,\"calories\":25,\"active_minutes\":8,\"steps_goal\":6000}"});
            String sleep = "INSERT INTO sleep_segment VALUES (?,?,0,?,?)";
            db.execSQL(sleep, new Object[]{midnight - 7200, midnight + 6 * 3600, 1, "{\"duration\":460}"});
            db.execSQL(sleep, new Object[]{midnight, midnight + 9 * 3600, 0, "{\"duration\":500}"});
            db.execSQL(sleep, new Object[]{midnight + 43200, midnight + 45000, 1, "{\"duration\":30}"});
            for (int offset : new int[]{0, 120, 3600, 86400}) {
                db.execSQL("INSERT INTO stand_record VALUES (?,0)", new Object[]{midnight + offset});
            }
            FitnessDatabase.readTables(db, s, zone);
            assertEquals(187, s.get(STEPS));
            assertEquals(6000, s.get(STEP_GOAL));
            assertEquals(8, s.get(MINUTES));
            assertEquals(2, s.get(COUNT));
            assertEquals(460, s.get(SLEEP));
        }
    }

    @Test public void cacheExpiresAtMidnight() {
        Stats yesterday = new Stats(LocalDate.now().minusDays(1));
        yesterday.put(STEPS, 10300);
        assertEquals(-1, Stats.today(yesterday.pack()).get(STEPS));
    }
}
