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

package com.vagell.kv4pht.data.migrations;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/**
 * Gives memories a kind, a comment, a position, their own access tone and an order. Memories with
 * an offset become repeaters, and all keep the order in which they were added.
 */
public class MigrationFrom9To10 extends Migration {
    public MigrationFrom9To10() {
        super(9, 10);
    }

    @Override
    public void migrate(@NonNull SupportSQLiteDatabase database) {
        String table = "ALTER TABLE channel_memories ADD COLUMN ";
        database.execSQL(table + "kind TEXT NOT NULL DEFAULT 'frequency'");
        database.execSQL(table + "comment TEXT NOT NULL DEFAULT ''");
        database.execSQL(table + "latitude REAL");
        database.execSQL(table + "longitude REAL");
        database.execSQL(table + "access_tone_hz INTEGER");
        database.execSQL(table + "access_tone_ms INTEGER");
        database.execSQL(table + "sort_order INTEGER NOT NULL DEFAULT 0");
        database.execSQL("UPDATE channel_memories SET kind = 'repeater' WHERE `offset` != 0");
        database.execSQL("UPDATE channel_memories SET sort_order = memoryId");
    }
}
