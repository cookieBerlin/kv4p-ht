package com.vagell.kv4pht.data.migrations;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.AprsListFilter;
import java.util.Collections;

/** Adds what the packet list and the chats remember about an event. Nothing stored changes. */
public class MigrationFrom10To11 extends Migration {
    public MigrationFrom10To11() {
        super(10, 11);
    }

    @Override
    public void migrate(@NonNull SupportSQLiteDatabase database) {
        database.execSQL("CREATE TABLE IF NOT EXISTS `aprs_event_flags` (`event_id` INTEGER NOT NULL, "
            + "`unkept` INTEGER NOT NULL DEFAULT 0, `resent` INTEGER NOT NULL DEFAULT 0, "
            + "PRIMARY KEY(`event_id`), FOREIGN KEY(`event_id`) REFERENCES `aprs_events`(`id`) "
            + "ON UPDATE NO ACTION ON DELETE CASCADE )");
        // Version 10 kept everything. Where there are packets, no time limit starts by itself.
        database.execSQL("INSERT OR IGNORE INTO `app_settings` (`name`, `value`) "
            + "SELECT 'aprsKeepPacketDays', '0' WHERE EXISTS (SELECT 1 FROM `aprs_events`)");
        // The setting "only mine" is now the filter "only for me".
        database.execSQL("INSERT OR IGNORE INTO `app_settings` (`name`, `value`) "
            + "SELECT ?, ? WHERE EXISTS (SELECT 1 FROM `app_settings` "
            + "WHERE `name` = ? AND `value` = 'mine')",
            new Object[] {AppSetting.SETTING_APRS_LIST_FILTER,
                new AprsListFilter("", Collections.emptySet(), true).encode(),
                AppSetting.SETTING_APRS_DESTINATION_FILTER});
    }
}
