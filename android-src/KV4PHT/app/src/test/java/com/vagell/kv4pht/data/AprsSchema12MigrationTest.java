package com.vagell.kv4pht.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.room.Room;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Version 12 remembers which events the simulator brought; the data of version 11 stays. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AprsSchema12MigrationTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void whatWasStoredIsNotSimulated() throws Exception {
        File file = context.getDatabasePath("migrate-12");
        file.getParentFile().mkdirs();
        JSONObject schema = new JSONObject(new String(Files.readAllBytes(new File(
            "schemas/com.vagell.kv4pht.data.AppDatabase/11.json").toPath()), StandardCharsets.UTF_8))
            .getJSONObject("database");
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            JSONArray entities = schema.getJSONArray("entities");
            for (int i = 0; i < entities.length(); i++) {
                JSONObject entity = entities.getJSONObject(i);
                String table = entity.getString("tableName");
                database.execSQL(entity.getString("createSql").replace("${TABLE_NAME}", table));
                JSONArray indices = entity.optJSONArray("indices");
                for (int j = 0; indices != null && j < indices.length(); j++) {
                    database.execSQL(indices.getJSONObject(j).getString("createSql").replace("${TABLE_NAME}", table));
                }
            }
            JSONArray setup = schema.getJSONArray("setupQueries");
            for (int i = 0; i < setup.length(); i++) {
                database.execSQL(setup.getString(i));
            }
            database.execSQL("INSERT INTO aprs_events (id, type, first_seen_ms, last_seen_ms, from_callsign,"
                + " position_lat, position_long, temperature, humidity, pressure, rain, snow, wind_force)"
                + " VALUES (1, 3, 5, 5, 'N0CALL', 0, 0, 0, 0, 0, 0, 0, 0)");
            database.execSQL("INSERT INTO aprs_feed (feed_key, event_id, sort_time_ms) VALUES ('event:1', 1, 5)");
            database.execSQL("INSERT INTO aprs_event_flags (event_id, resent) VALUES (1, 1)");
            database.setVersion(11);
        }

        AppDatabase database = Room.databaseBuilder(context, AppDatabase.class, "migrate-12")
            .addMigrations(AppDatabase.migrations()).allowMainThreadQueries().build();
        AprsHistory.Page page = new AprsHistory(database, () -> 10).page(AprsListFilter.NONE, "N0CALL", 10);
        assertEquals(false, page.rows.get(0).simulated);
        assertEquals(true, database.aprsHistoryDao().flags(1).resent);
        database.close();
    }
}
