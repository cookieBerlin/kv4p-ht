package com.vagell.kv4pht.data;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.PrimaryKey;

/**
 * What the app remembers about an event besides what the APRS controller writes, which would
 * overwrite it in the event itself. An event without a row is stored and not sent again.
 */
@Entity(
    tableName = "aprs_event_flags",
    foreignKeys = @ForeignKey(
        entity = AprsEventEntity.class,
        parentColumns = "id",
        childColumns = "event_id",
        onDelete = ForeignKey.CASCADE))
public class AprsEventFlags {
    @PrimaryKey
    @ColumnInfo(name = "event_id")
    public long eventId;
    /** Goes when the app ends, as the history settings say. */
    @ColumnInfo(name = "unkept", defaultValue = "0")
    public boolean unkept;
    /** Sent again from a chat, which shows the new message instead. */
    @ColumnInfo(name = "resent", defaultValue = "0")
    public boolean resent;
    /** Sent or received by the simulator, not on air. */
    @ColumnInfo(name = "simulated", defaultValue = "0")
    public boolean simulated;
}
