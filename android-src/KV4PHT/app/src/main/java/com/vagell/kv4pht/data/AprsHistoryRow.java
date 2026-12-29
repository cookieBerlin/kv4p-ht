package com.vagell.kv4pht.data;

import androidx.room.ColumnInfo;

/** A row of the packet list with whether it is stored. */
class AprsHistoryRow extends RoomAprsFeedRow {
    @ColumnInfo(name = "is_stored")
    public boolean stored;
    @ColumnInfo(name = "is_simulated")
    public boolean simulated;
}
