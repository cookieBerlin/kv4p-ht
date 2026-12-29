/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.data;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import java.io.File;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;

import com.vagell.kv4pht.data.migrations.*;

/**
 * Singleton Room database for kv4p HT application.
 */
@Database(
    version = AppDatabase.VERSION,
    entities = {
        AppSetting.class,
        ChannelMemory.class,
        AprsPacketEntity.class,
        AprsEventEntity.class,
        AprsFeedItem.class,
        AprsEventFlags.class
    }
)
@SuppressWarnings("java:S6548")
public abstract class AppDatabase extends RoomDatabase {
    public static final int VERSION = 12;
    private static final String NAME = "kv4pht-db";


    public abstract AppSettingDao appSettingDao();
    public abstract ChannelMemoryDao channelMemoryDao();
    public abstract AprsPacketDao aprsPacketDao();
    public abstract AprsEventDao aprsEventDao();
    public abstract AprsHistoryDao aprsHistoryDao();

    // Migrations
    public static final Migration MIGRATION_1_2 = new MigrationFrom1To2();
    public static final Migration MIGRATION_2_3 = new MigrationFrom2To3();
    public static final Migration MIGRATION_3_4 = new MigrationFrom3To4();
    public static final Migration MIGRATION_4_5 = new MigrationFrom4To5();
    public static final Migration MIGRATION_5_6 = new MigrationFrom5To6();
    public static final Migration MIGRATION_6_7 = new MigrationFrom6To7();
    public static final Migration MIGRATION_7_8 = new MigrationFrom7To8();
    public static final Migration MIGRATION_8_9 = new MigrationFrom8To9();
    public static final Migration MIGRATION_9_10 = new MigrationFrom9To10();
    public static final Migration MIGRATION_10_11 = new MigrationFrom10To11();
    public static final Migration MIGRATION_11_12 = new MigrationFrom11To12();

    public static Migration[] migrations() {
        return new Migration[] {MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
            MIGRATION_10_11, MIGRATION_11_12};
    }

    @SuppressWarnings({"java:S3077", "java:S3008"})
    private static volatile AppDatabase INSTANCE;

    /**
     * Returns the singleton instance of the database.
     * Thread-safe and scoped to the application context.
     */
    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = buildDatabase(context);
                }
            }
        }
        return INSTANCE;
    }

    /**
     * Internal builder for the Room database. There is no destructive fallback: without a migration,
     * as for a database of a newer version of the app, opening fails and the data stays.
     */
    private static AppDatabase buildDatabase(Context context) {
        return Room.databaseBuilder(context, AppDatabase.class, NAME)
            .addMigrations(migrations())
            .build();
    }

    /**
     * Whether a newer version of the app has written the data, which this one must leave alone.
     * Only reads; a file that cannot be read is left to the usual way of opening it.
     */
    public static boolean isFromNewerVersion(Context context) {
        File file = context.getDatabasePath(NAME);
        if (!file.exists()) {
            return false;
        }
        // Without a handler of its own, Android deletes a file it takes for damaged.
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(file.getPath(), null,
                SQLiteDatabase.OPEN_READONLY, damaged -> { })) {
            return database.getVersion() > VERSION;
        } catch (SQLiteException e) {
            return false;
        }
    }

    /** One setting of a file that must not be opened as this version's; empty if it cannot be read. */
    public static String readSetting(Context context, String name) {
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(context.getDatabasePath(NAME).getPath(),
                null, SQLiteDatabase.OPEN_READONLY, damaged -> { });
             Cursor found = database.rawQuery("SELECT value FROM app_settings WHERE name = ?",
                 new String[] {name})) {
            return found.moveToFirst() && found.getString(0) != null ? found.getString(0) : "";
        } catch (SQLiteException e) {
            return "";
        }
    }

    public void saveAppSetting(String key, String value) {
        AppSettingDao dao = appSettingDao();
        AppSetting setting = dao.getByName(key);
        if (setting == null) {
            setting = new AppSetting(key, value);
            dao.insertAll(setting);
        } else {
            setting.value = value;
            dao.update(setting);
        }
    }
}
