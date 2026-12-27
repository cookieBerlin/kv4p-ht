package com.vagell.kv4pht.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.room.Room;
import io.github.dkaukov.aprs.AprsEvent;
import io.github.dkaukov.aprs.AprsPacket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The stored packets: what is kept, what is found and what goes (ADR-0057). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AprsHistoryTest {
    private static final long DAY = 24 * 60 * 60_000L;
    private static final long NOW = 1_000 * DAY;

    private AppDatabase database;
    private AprsHistory history;
    private RoomAprsRepository repository;

    @Before public void open() {
        database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase.class)
            .allowMainThreadQueries().build();
        database.saveAppSetting(AppSetting.SETTING_CALLSIGN, "N0CALL-7");
        history = new AprsHistory(database, () -> NOW);
        AprsFeedRepository feed = new AprsFeedRepository(history::page, task -> { }, () -> "N0CALL-7");
        repository = new RoomAprsRepository(database, feed);
        repository.setHistory(history);
    }

    @After public void close() {
        database.close();
    }

    private long add(int type, String from, String to, long atMs, boolean internet, String raw) {
        AprsEvent event = AprsEvent.builder().type(type).fromCallsign(from).toCallsign(to)
            .firstSeenMs(atMs).lastSeenMs(atMs).internetOnly(internet).packetCount(1).build();
        return repository.inTransaction(() -> {
            long id = repository.insert(event);
            repository.insert(AprsPacket.builder().eventId(id).timestampMs(atMs).source("RX_RF").rawTnc2(raw).build());
            repository.onEventPersisted(event.toBuilder().id(id).build());
            return id;
        });
    }

    private long position(String from, long atMs) {
        return add(AprsEvent.POSITION_TYPE, from, null, atMs, false, from + ">APRS:!");
    }

    private long message(String from, String to, long atMs) {
        return add(AprsEvent.MESSAGE_TYPE, from, to, atMs, false, from + ">APRS::" + to);
    }

    private static List<String> senders(List<AprsFeedRow> rows) {
        List<String> senders = new ArrayList<>();
        for (AprsFeedRow row : rows) senders.add(row.event.getFromCallsign());
        return senders;
    }

    private List<String> shown(AprsListFilter filter) {
        return senders(history.page(filter, "N0CALL-7", 500).rows);
    }

    @Test public void thePageHoldsTheNewestOldestFirstAndSaysIfThereIsMore() {
        position("A1", 3);
        position("A2", 1);
        position("A3", 2);
        AprsHistory.Page page = history.page(AprsListFilter.NONE, "N0CALL", 2);
        assertEquals(Arrays.asList("A3", "A1"), senders(page.rows));
        assertTrue(page.hasMore);
        assertFalse(history.page(AprsListFilter.NONE, "N0CALL", 3).hasMore);
    }

    @Test public void theFilterGoesOverEverythingStored() {
        position("N2CALL", 1);
        message("N4CALL", "N2CALL", 2);
        message("N4CALL", "N0CALL-9", 3);
        message("N0CALL", "BLN1CQ", 4);
        message("N6CALL", "BLN1CQ", 5);

        assertEquals(Arrays.asList("N2CALL", "N4CALL"),
            shown(new AprsListFilter("n2", Collections.emptySet(), false)));
        assertEquals(Collections.singletonList("N2CALL"), shown(new AprsListFilter("",
            Collections.singleton(AprsEvent.POSITION_TYPE), false)));
        // For me: messages from or to this station with any SSID, the types waiting.
        assertEquals(Arrays.asList("N4CALL", "N0CALL"), shown(new AprsListFilter("",
            new HashSet<>(Collections.singleton(AprsEvent.POSITION_TYPE)), true)));
    }

    @Test public void internetPacketsStayOnlyWhenChosenAndMessagesForThisStationAlways() {
        long other = add(AprsEvent.POSITION_TYPE, "N2CALL", null, NOW, true, "a");
        long mine = add(AprsEvent.MESSAGE_TYPE, "N2CALL", "N0CALL", NOW, true, "b");
        long heard = position("N4CALL", NOW);
        assertFalse(isStored(other));
        assertTrue(isStored(mine));
        assertTrue(isStored(heard));
        assertEquals(2, history.storedCount());

        history.startSession();
        assertEquals(Arrays.asList("N2CALL", "N4CALL"), shown(AprsListFilter.NONE));
        assertEquals(2, database.aprsPacketDao().getAll().size());
    }

    @Test public void anInternetPacketLaterHeardOnAirIsStored() {
        long id = add(AprsEvent.POSITION_TYPE, "N2CALL", null, NOW, true, "a");
        AprsEvent heard = repository.findById(id).toBuilder().internetOnly(false).build();
        repository.update(heard);
        repository.onEventPersisted(heard);
        assertTrue(isStored(id));
    }

    @Test public void withKeepingOffNothingNewStaysButWhatWasStoredDoes() {
        position("N2CALL", NOW);
        database.saveAppSetting(AppSetting.SETTING_APRS_KEEP_PACKETS, "false");
        long mine = message("N4CALL", "N0CALL", NOW);
        assertFalse(isStored(mine));
        history.startSession();
        assertEquals(Collections.singletonList("N2CALL"), shown(AprsListFilter.NONE));
    }

    @Test public void oldPacketsGoByTheirTimeAndMessagesByTheirs() {
        position("OLD", NOW - 31 * DAY);
        position("NEW", NOW - 29 * DAY);
        message("N2CALL", "N0CALL", NOW - 400 * DAY);
        message("N4CALL", "N6CALL", NOW - 31 * DAY);

        assertTrue(history.prune());
        assertEquals(Arrays.asList("N2CALL", "NEW"), shown(AprsListFilter.NONE));
        assertFalse(history.prune());

        database.saveAppSetting(AppSetting.SETTING_APRS_KEEP_MESSAGES_DAYS, "365");
        database.saveAppSetting(AppSetting.SETTING_APRS_KEEP_DAYS, "0");
        position("ANCIENT", NOW - 900 * DAY);
        assertTrue(history.prune());
        assertEquals(Arrays.asList("ANCIENT", "NEW"), shown(AprsListFilter.NONE));
    }

    @Test public void aMessageStillWaitingIsNotRemoved() {
        long id = message("N0CALL-7", "N2CALL", NOW - 400 * DAY);
        database.saveAppSetting(AppSetting.SETTING_APRS_KEEP_MESSAGES_DAYS, "30");
        repository.update(repository.findById(id).toBuilder().deliveryState(AprsEvent.DELIVERY_PENDING).build());
        history.prune();
        assertEquals(1, shown(AprsListFilter.NONE).size());
    }

    @Test public void deletingTakesThePacketsAlong() {
        long first = position("N2CALL", 1);
        position("N4CALL", 2);
        history.delete(Collections.singletonList(first));
        assertEquals(Collections.singletonList("N4CALL"), shown(AprsListFilter.NONE));
        assertEquals(1, database.aprsPacketDao().getAll().size());
        history.deleteAll();
        assertTrue(shown(AprsListFilter.NONE).isEmpty());
        assertTrue(database.aprsPacketDao().getAll().isEmpty());
    }

    @Test public void theExportTakesAllThatFitsWithTheNewestPacketAsAText() {
        long id = position("N2CALL", 1);
        repository.insert(AprsPacket.builder().eventId(id).timestampMs(2).source("RX_RF").rawTnc2("second").build());
        position("N4CALL", 2);
        List<AprsHistory.Exported> all = history.export(AprsListFilter.NONE, "N0CALL");
        assertEquals(2, all.size());
        assertEquals("second", all.get(0).rawLine);
        assertEquals("N4CALL", all.get(1).event.getFromCallsign());
    }

    private boolean isStored(long id) {
        for (AprsFeedRow row : history.page(AprsListFilter.NONE, "N0CALL", 500).rows) {
            if (row.event.getId() == id) return row.stored;
        }
        throw new AssertionError("not listed");
    }
}
