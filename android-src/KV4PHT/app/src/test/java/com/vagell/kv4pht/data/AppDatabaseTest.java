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
import static org.junit.Assert.fail;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AppDatabaseTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Before @After public void forgetTheInstance() {
        ReflectionHelpers.setStaticField(AppDatabase.class, "INSTANCE", null);
    }

    @Test public void aDatabaseOfANewerVersionIsRefusedAndKept() {
        File file = context.getDatabasePath("kv4pht-db");
        file.getParentFile().mkdirs();
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            database.execSQL("CREATE TABLE channel_memories (name TEXT)");
            database.execSQL("INSERT INTO channel_memories VALUES ('Kept')");
            database.setVersion(1000);
        }

        try {
            AppDatabase.getInstance(context).getOpenHelper().getWritableDatabase();
            fail("Opened a database of a newer version");
        } catch (IllegalStateException expected) {
            // Better than losing the data.
        }

        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null);
             Cursor rows = database.rawQuery("SELECT name FROM channel_memories", null)) {
            assertEquals(1000, database.getVersion());
            assertEquals(1, rows.getCount());
        }
    }
}
