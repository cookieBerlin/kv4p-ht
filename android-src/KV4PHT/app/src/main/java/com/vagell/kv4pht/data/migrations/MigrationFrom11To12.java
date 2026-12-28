package com.vagell.kv4pht.data.migrations;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Remembers which events the simulator brought. Nothing stored changes. */
public class MigrationFrom11To12 extends Migration {
    public MigrationFrom11To12() {
        super(11, 12);
    }

    @Override
    public void migrate(@NonNull SupportSQLiteDatabase database) {
        database.execSQL("ALTER TABLE `aprs_event_flags` ADD COLUMN `simulated` INTEGER NOT NULL DEFAULT 0");
    }
}
