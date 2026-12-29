/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2026 Vance Vagell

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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.room.Room;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The packets with a position the map reads, with symbol and removal from the newest packet itself. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class AprsPositionsTest {
    private AppDatabase database;

    @Before public void open() {
        database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase.class)
            .allowMainThreadQueries().build();
    }

    @After public void close() {
        database.close();
    }

    private long store(int type, String from, double latitude, long seenMs, String raw) {
        AprsEventEntity event = new AprsEventEntity();
        event.type = type;
        event.fromCallsign = from;
        event.positionLat = latitude;
        event.positionLong = latitude == 0 ? 0 : -72;
        event.firstSeenMs = seenMs;
        event.lastSeenMs = seenMs;
        long id = database.aprsEventDao().insert(event);
        if (raw != null) {
            AprsPacketEntity packet = new AprsPacketEntity();
            packet.eventId = id;
            packet.timestampMs = seenMs;
            packet.rawTnc2 = raw;
            database.aprsPacketDao().insert(packet);
        }
        return id;
    }

    @Test public void onlyPacketsWithAPositionSinceThenNewestFirst() {
        store(AprsEvent.POSITION_TYPE, "N1CALL", 49, 100, null);
        store(AprsEvent.POSITION_TYPE, "N2CALL", 49, 300, null);
        store(AprsEvent.POSITION_TYPE, "N3CALL", 0, 400, null);
        store(AprsEvent.STATUS_TYPE, "N4CALL", 49, 400, null);
        store(AprsEvent.WEATHER_TYPE, "N5CALL", 49, 200, null);
        List<AprsPositions.Heard> heard = AprsPositions.read(database, 150, 10);
        assertEquals(2, heard.size());
        assertEquals("N2CALL", heard.get(0).event.getFromCallsign());
        assertEquals("N5CALL", heard.get(1).event.getFromCallsign());
        assertEquals(1, AprsPositions.read(database, Long.MIN_VALUE, 1).size());
    }

    @Test public void theSymbolComesFromThePacket() {
        store(AprsEvent.POSITION_TYPE, "N1CALL", 49, 100, "N1CALL>APRS,TCPIP*:=4903.50N/07201.75W>Mobile");
        store(AprsEvent.POSITION_TYPE, "N2CALL", 49, 50, "not a packet");
        List<AprsPositions.Heard> heard = AprsPositions.read(database, 0, 10);
        assertEquals("/>", heard.get(0).symbol);
        assertFalse(heard.get(0).removed);
        assertNull(heard.get(1).symbol);
    }

    @Test public void aKilledObjectIsMarkedAsRemoved() {
        store(AprsEvent.OBJECT_TYPE, "N1CALL", 49, 100,
            "N1CALL>APRS,TCPIP*:;OBJECT   _111111z4903.50N/07201.75W-Test object");
        assertTrue(AprsPositions.read(database, 0, 10).get(0).removed);
    }

    /** A position of a station, for tests of the map page. */
    public static void storePosition(AppDatabase database, String from, long seenMs) {
        AprsEventEntity event = new AprsEventEntity();
        event.type = AprsEvent.POSITION_TYPE;
        event.fromCallsign = from;
        event.positionLat = 49.5;
        event.positionLong = -72;
        event.lastSeenMs = seenMs;
        database.aprsEventDao().insert(event);
    }

    @Test public void whatTheSimulatorBroughtSaysSo() {
        AppDatabase database = androidx.room.Room.inMemoryDatabaseBuilder(
            org.robolectric.RuntimeEnvironment.getApplication(), AppDatabase.class).allowMainThreadQueries().build();
        storePosition(database, "N1CALL", 1000);
        storePosition(database, "N2CALL", 2000);
        AprsEventFlags flags = new AprsEventFlags();
        flags.eventId = database.aprsHistoryDao().positioned(
            java.util.List.of(io.github.dkaukov.aprs.AprsEvent.POSITION_TYPE), 0, 10).get(0).id;
        flags.simulated = true;
        database.aprsHistoryDao().save(flags);
        java.util.List<AprsPositions.Heard> heard = AprsPositions.read(database, 0, 10);
        org.junit.Assert.assertTrue(heard.get(0).simulated);
        org.junit.Assert.assertFalse(heard.get(1).simulated);
        database.close();
    }
}
