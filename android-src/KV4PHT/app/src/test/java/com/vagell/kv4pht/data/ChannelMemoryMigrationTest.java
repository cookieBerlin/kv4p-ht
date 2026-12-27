/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program. If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.room.Room;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Builds a database from an exported schema and lets Room migrate and validate it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ChannelMemoryMigrationTest {
    private final Context context = RuntimeEnvironment.getApplication();

    private void create(String name, int version, String... statements) throws Exception {
        File file = context.getDatabasePath(name);
        file.getParentFile().mkdirs();
        JSONObject schema = new JSONObject(new String(Files.readAllBytes(new File(
            "schemas/com.vagell.kv4pht.data.AppDatabase/" + version + ".json").toPath()), StandardCharsets.UTF_8))
            .getJSONObject("database");
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            JSONArray entities = schema.getJSONArray("entities");
            for (int i = 0; i < entities.length(); i++) {
                JSONObject entity = entities.getJSONObject(i);
                String table = entity.getString("tableName");
                String sql = entity.getString("createSql").replace("${TABLE_NAME}", table);
                if (version == 6) {
                    // 6.json was exported late: the column only comes with the migration to 7.
                    sql = sql.replace(", `relay_callsign` TEXT", "");
                }
                database.execSQL(sql);
                JSONArray indices = entity.optJSONArray("indices");
                for (int j = 0; indices != null && j < indices.length(); j++) {
                    database.execSQL(indices.getJSONObject(j).getString("createSql").replace("${TABLE_NAME}", table));
                }
            }
            JSONArray setup = schema.getJSONArray("setupQueries");
            for (int i = 0; i < setup.length(); i++) {
                database.execSQL(setup.getString(i));
            }
            for (String statement : statements) {
                database.execSQL(statement);
            }
            database.setVersion(version);
        }
    }

    private AppDatabase open(String name) {
        AppDatabase database = Room.databaseBuilder(context, AppDatabase.class, name)
            .addMigrations(AppDatabase.migrations()).allowMainThreadQueries().build();
        database.getOpenHelper().getWritableDatabase();
        return database;
    }

    @Test public void version9KeepsAllDataAndTellsRepeatersFromFrequencies() throws Exception {
        String insert = "INSERT INTO channel_memories (memoryId, name, frequency, `offset`, tx_tone, `group`,"
            + " rx_tone, offset_khz, skip_during_scan) VALUES ";
        create("nine", 9,
            insert + "(3, 'Simplex', '145.5000', 0, 'None', 'Local', 'None', 600, 0)",
            insert + "(5, 'Up', '439.0000', 2, '88.5', 'Other', '67', 7600, 1)",
            insert + "(9, 'Down', '145.6000', 1, 'None', 'Local', 'None', 600, 0)");
        AppDatabase database = open("nine");
        List<ChannelMemory> memories = database.channelMemoryDao().getAll();
        assertEquals(3, memories.size());
        ChannelMemory up = memories.get(1);
        assertEquals(5, up.memoryId);
        assertEquals("Up", up.name);
        assertEquals("439.0000", up.frequency);
        assertEquals("88.5", up.txTone);
        assertEquals("67", up.rxTone);
        assertEquals("Other", up.group);
        assertEquals(7600, up.offsetKhz);
        assertEquals(true, up.skipDuringScan);
        assertEquals("repeater", up.kind);
        assertEquals("", up.comment);
        assertNull(up.latitude);
        assertNull(up.accessToneHz);
        assertNull(up.accessToneLengthMs);
        assertEquals("frequency", memories.get(0).kind);
        assertEquals("repeater", memories.get(2).kind);
        assertEquals(3, memories.get(0).sortOrder);
        assertEquals(9, memories.get(2).sortOrder);
        database.close();
    }

    @Test public void everyExportedVersionStillReachesTheCurrentOne() throws Exception {
        for (int version = 2; version < 10; version++) {
            create("from" + version, version);
            open("from" + version).close();
        }
    }
}
