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

/** Version 11 adds what the packet list keeps about an event; the data of version 10 stays. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AprsSchema11MigrationTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void theStoredPacketsStayAndCountAsStored() throws Exception {
        File file = context.getDatabasePath("migrate-11");
        file.getParentFile().mkdirs();
        JSONObject schema = new JSONObject(new String(Files.readAllBytes(new File(
            "schemas/com.vagell.kv4pht.data.AppDatabase/10.json").toPath()), StandardCharsets.UTF_8))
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
            database.execSQL("INSERT INTO app_settings (name, value) VALUES ('callsign', 'N0CALL')");
            database.execSQL("INSERT INTO app_settings (name, value) VALUES ('aprsDestinationFilter', 'mine')");
            database.setVersion(10);
        }

        AppDatabase database = Room.databaseBuilder(context, AppDatabase.class, "migrate-11")
            .addMigrations(AppDatabase.migrations()).allowMainThreadQueries().build();
        AprsHistory.Page page = new AprsHistory(database, () -> 10).page(AprsListFilter.NONE, "N0CALL", 10);
        assertEquals(1, page.rows.size());
        assertEquals(true, page.rows.get(0).stored);
        assertEquals("N0CALL", database.appSettingDao().getByName("callsign").value);
        assertNull(database.aprsHistoryDao().flags(1));
        // Whoever has packets from before keeps them: the new time limit is for new users.
        assertEquals("0", database.appSettingDao().getByName(AppSetting.SETTING_APRS_KEEP_DAYS).value);
        // "Only mine" is now "Only for me".
        assertEquals(true, AprsListFilter.decode(database.appSettingDao()
            .getByName(AppSetting.SETTING_APRS_LIST_FILTER).value).forMe);
        database.close();
    }
}
