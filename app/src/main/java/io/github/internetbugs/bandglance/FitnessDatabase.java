package io.github.internetbugs.bandglance;

import static io.github.internetbugs.bandglance.Stats.Field.*;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/** Runs on a worker in Mi Fitness. Only open a single, unambiguous account. */
final class FitnessDatabase {
    private static final String TAG = "BandGlance";

    static Stats read(Context context) {
        File root = context.getDatabasePath("fitness.db").getParentFile();
        Stats stats = new Stats(LocalDate.now());
        List<File> folders = new ArrayList<>();
        findAccounts(root, 2, folders);
        if (folders.size() != 1) {
            Log.d(TAG, "No unique fitness database, using home values");
            return stats;
        }
        File folder = folders.get(0);
        for (String name : new String[]{"fitness_summary", "fitness_data", "fitness.db"}) {
            File file = new File(folder, name);
            if (!file.isFile()) continue;
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null,
                    SQLiteDatabase.OPEN_READONLY, ignored -> { })) {
                readTables(db, stats, ZoneId.systemDefault());
            } catch (RuntimeException error) {
                Log.w(TAG, "Cannot read " + name + " (" + error.getClass().getSimpleName() + ")");
            }
        }
        return stats;
    }

    private static void findAccounts(File dir, int depth, List<File> found) {
        if (dir == null || found.size() > 1) return;
        if (new File(dir, "fitness_data").isFile() || new File(dir, "fitness_summary").isFile()
                || new File(dir, "fitness.db").isFile()) {
            found.add(dir);
        }
        if (depth == 0) return;
        File[] children = dir.listFiles(File::isDirectory);
        if (children != null) {
            for (File child : children) findAccounts(child, depth - 1, found);
        }
    }

    static void readTables(SQLiteDatabase db, Stats stats, ZoneId zone) {
        try (Cursor tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' "
                + "AND name IN ('daily_report','sleep_segment','stand_record')", null)) {
            while (tables.moveToNext()) {
                String table = tables.getString(0);
                try {
                    switch (table) {
                        case "daily_report" -> readReport(db, stats, zone);
                        case "sleep_segment" -> readSleep(db, stats, zone);
                        case "stand_record" -> readCount(db, stats, zone);
                    }
                } catch (RuntimeException incompatible) {
                    Log.w(TAG, "Unsupported columns in " + table);
                }
            }
        }
    }

    private static void readReport(SQLiteDatabase db, Stats stats, ZoneId zone) {
        try (Cursor rows = db.rawQuery("SELECT * FROM daily_report WHERE dataType='activity' "
                + "ORDER BY timeInZero DESC LIMIT 4", null)) {
            int deleted = rows.getColumnIndex("isDeleted");
            while (rows.moveToNext()) {
                if (deleted >= 0 && rows.getInt(deleted) != 0) continue;
                long time = rows.getLong(rows.getColumnIndexOrThrow("timeInZero"));
                Instant instant = Instant.ofEpochMilli(HealthRecords.millis(time));
                // timeInZero is usually local midnight encoded as UTC. Some builds use epoch time.
                ZoneId reportZone = instant.atZone(ZoneOffset.UTC).toLocalTime().toSecondOfDay() == 0
                        ? ZoneOffset.UTC : zone;
                if (!instant.atZone(reportZone).toLocalDate().equals(stats.day)) continue;
                if (rows.isNull(rows.getColumnIndexOrThrow("value"))) continue;
                try {
                    HealthRecords.activity(stats, new JSONObject(rows.getString(rows.getColumnIndexOrThrow("value"))));
                    return;
                } catch (JSONException ignored) {
                    // A partial report may be followed by a complete one for today.
                }
            }
        }
    }

    private static void readSleep(SQLiteDatabase db, Stats stats, ZoneId zone) {
        try (Cursor rows = db.rawQuery("SELECT time,endTime,value FROM sleep_segment "
                + "WHERE isDeleted=0 AND isComplete=1 ORDER BY endTime DESC LIMIT 16", null)) {
            while (rows.moveToNext()) {
                long end = rows.getLong(1);
                if (HealthRecords.millis(end) < stats.day.atStartOfDay(zone).toInstant().toEpochMilli()) break;
                if (rows.isNull(2)) continue;
                try {
                    int minutes = HealthRecords.nightMinutes(stats.day, zone, rows.getLong(0), end,
                            new JSONObject(rows.getString(2)));
                    if (minutes > stats.get(SLEEP)) stats.put(SLEEP, minutes);
                } catch (JSONException ignored) {
                    // Ignore only the malformed segment.
                }
            }
        }
    }

    private static void readCount(SQLiteDatabase db, Stats stats, ZoneId zone) {
        if (stats.get(COUNT) >= 0) return;
        long start = stats.day.atStartOfDay(zone).toEpochSecond();
        long end = stats.day.plusDays(1).atStartOfDay(zone).toEpochSecond();
        String[] range = {Long.toString(start), Long.toString(end),
                Long.toString(start * 1000), Long.toString(end * 1000)};
        try (Cursor rows = db.rawQuery("SELECT time FROM stand_record WHERE isDeleted=0 "
                + "AND ((time>=? AND time<?) OR (time>=? AND time<?))", range)) {
            boolean[] hours = new boolean[24];
            int count = 0;
            while (rows.moveToNext()) {
                int hour = Instant.ofEpochMilli(HealthRecords.millis(rows.getLong(0))).atZone(zone).getHour();
                if (!hours[hour]) count++;
                hours[hour] = true;
            }
            if (count > 0) stats.put(COUNT, count);
        }
    }
}
