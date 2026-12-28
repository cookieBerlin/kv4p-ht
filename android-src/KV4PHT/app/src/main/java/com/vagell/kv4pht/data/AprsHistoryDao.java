package com.vagell.kv4pht.data;

import androidx.room.ColumnInfo;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

/** What the packet list, its export and its limits ask of the stored packets (ADR-0057). */
@Dao
public interface AprsHistoryDao {
    String FILTERED = "FROM aprs_feed f INNER JOIN aprs_events e ON e.id = f.event_id "
        + "LEFT JOIN aprs_event_flags x ON x.event_id = e.id "
        + "WHERE (:term = '' OR instr(upper(IFNULL(e.from_callsign, '') || ' ' "
        + "|| IFNULL(e.to_callsign, '')), :term) > 0) "
        + "AND (:forMe = 0 OR (e.type = :messageType AND :own != '' "
        + "AND (instr(upper(IFNULL(e.from_callsign, '')) || '-', :own || '-') = 1 "
        + "OR instr(upper(IFNULL(e.to_callsign, '')) || '-', :own || '-') = 1))) "
        + "AND (:forMe = 1 OR :allTypes = 1 OR e.type IN (:types)) ";

    String COLUMNS = "SELECT f.feed_key, f.sort_time_ms, f.event_count, "
        + "IFNULL(x.unkept, 0) = 0 AS is_stored, IFNULL(x.simulated, 0) AS is_simulated, e.* ";

    /** The newest that fit, newest first; {@code -1} for no limit. */
    @Query(COLUMNS + FILTERED + "ORDER BY f.sort_time_ms DESC, e.id DESC LIMIT :limit")
    List<AprsHistoryRow> page(String term, boolean forMe, int messageType, String own,
                              boolean allTypes, List<Integer> types, int limit);

    class Raw {
        @ColumnInfo(name = "event_id") public long eventId;
        @ColumnInfo(name = "raw_tnc2") public String rawTnc2;
    }

    @Query("SELECT event_id, raw_tnc2 FROM aprs_packets "
        + "WHERE event_id IS NOT NULL AND raw_tnc2 IS NOT NULL ORDER BY id")
    List<Raw> rawPackets();

    class Aged {
        public long id;
        public int type;
        @ColumnInfo(name = "from_callsign") public String fromCallsign;
        @ColumnInfo(name = "to_callsign") public String toCallsign;
        @ColumnInfo(name = "last_seen_ms") public long lastSeenMs;
        @ColumnInfo(name = "resent") public boolean resent;
    }

    /** Events older than {@code beforeMs}, apart from messages still waiting. */
    @Query("SELECT e.id, e.type, e.from_callsign, e.to_callsign, e.last_seen_ms, "
        + "IFNULL(x.resent, 0) AS resent FROM aprs_events e "
        + "LEFT JOIN aprs_event_flags x ON x.event_id = e.id "
        + "WHERE e.last_seen_ms < :beforeMs AND e.delivery_state != :pendingState")
    List<Aged> olderThan(long beforeMs, int pendingState);

    @Query("SELECT event_id FROM aprs_event_flags WHERE unkept = 1")
    List<Long> unkeptIds();

    @Query("SELECT id FROM aprs_events")
    List<Long> allIds();

    @Query("SELECT * FROM aprs_event_flags WHERE event_id = :eventId")
    AprsEventFlags flags(long eventId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void save(AprsEventFlags flags);

    @Query("DELETE FROM aprs_events WHERE id IN (:ids)")
    int deleteEvents(List<Long> ids);

    @Query("DELETE FROM aprs_packets WHERE event_id IN (:ids)")
    void deletePackets(List<Long> ids);

    /** Packets that belong to no event. */
    @Query("DELETE FROM aprs_packets WHERE event_id IS NULL AND timestamp_ms < :beforeMs")
    void deleteLoosePackets(long beforeMs);

    /** All messages from or to the callsign, with any SSID, oldest first. */
    @Query("SELECT * FROM aprs_events WHERE type = :messageType "
        + "AND (instr(upper(IFNULL(from_callsign, '')) || '-', :own || '-') = 1 "
        + "OR instr(upper(IFNULL(to_callsign, '')) || '-', :own || '-') = 1) "
        + "ORDER BY first_seen_ms, id")
    List<AprsEventEntity> messages(int messageType, String own);

    @Query("SELECT event_id FROM aprs_event_flags WHERE resent = 1")
    List<Long> resentIds();

    @Query("SELECT event_id FROM aprs_event_flags WHERE simulated = 1")
    List<Long> simulatedIds();

    @Query("SELECT COUNT(*) FROM aprs_events e LEFT JOIN aprs_event_flags x ON x.event_id = e.id "
        + "WHERE IFNULL(x.unkept, 0) = 0")
    int storedCount();

    /** The newest events of these types that have a position, for the map. */
    @Query("SELECT * FROM aprs_events WHERE type IN (:types) AND last_seen_ms >= :sinceMs "
        + "AND (position_lat != 0 OR position_long != 0) ORDER BY last_seen_ms DESC, id DESC LIMIT :limit")
    List<AprsEventEntity> positioned(List<Integer> types, long sinceMs, int limit);

    class Frame {
        @ColumnInfo(name = "event_id") public long eventId;
        @ColumnInfo(name = "raw_tnc2") public String rawTnc2;
        @ColumnInfo(name = "raw_ax25") public byte[] rawAx25;
    }

    /** The packets of these events, oldest first. */
    @Query("SELECT event_id, raw_tnc2, raw_ax25 FROM aprs_packets WHERE event_id IN (:ids) ORDER BY id")
    List<Frame> frames(List<Long> ids);
}
