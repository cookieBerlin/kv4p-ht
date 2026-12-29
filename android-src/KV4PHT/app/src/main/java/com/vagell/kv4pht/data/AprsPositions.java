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

import io.github.dkaukov.aprs.AprsEvent;
import io.github.dkaukov.aprs.parser.APRSData;
import io.github.dkaukov.aprs.parser.APRSPacket;
import io.github.dkaukov.aprs.parser.APRSTypes;
import io.github.dkaukov.aprs.parser.InformationField;
import io.github.dkaukov.aprs.parser.ObjectField;
import io.github.dkaukov.aprs.parser.Parser;
import io.github.dkaukov.aprs.parser.PositionField;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The packets with a position, for the map. Every packet is stored as it comes, so this is all that was
 * heard. The symbol of a station and the removal of an object are not in the schema; the newest packet
 * of each event tells them.
 */
public final class AprsPositions {
    /** So that "all" stays quick, as in the Apple app. */
    public static final int LIMIT = 5_000;
    private static final int CHUNK = 500;

    public static final class Heard {
        public final AprsEvent event;
        /** Whether the packet removes its object. */
        public final boolean removed;
        /** Table and code as in the packet, or null. */
        public final String symbol;

        /** Brought by the simulator, not heard on air. */
        public final boolean simulated;

        public Heard(AprsEvent event, boolean removed, String symbol) {
            this(event, removed, symbol, false);
        }

        public Heard(AprsEvent event, boolean removed, String symbol, boolean simulated) {
            this.event = event;
            this.removed = removed;
            this.symbol = symbol;
            this.simulated = simulated;
        }
    }

    private AprsPositions() {
    }

    /** Newest first. */
    public static List<Heard> read(AppDatabase database, long sinceMs, int limit) {
        List<AprsEventEntity> events = database.aprsHistoryDao().positioned(
            List.of(AprsEvent.POSITION_TYPE, AprsEvent.OBJECT_TYPE, AprsEvent.WEATHER_TYPE), sinceMs, limit);
        List<Long> ids = new ArrayList<>(events.size());
        for (AprsEventEntity event : events) ids.add(event.id);
        Map<Long, AprsHistoryDao.Frame> frames = new HashMap<>();
        for (int i = 0; i < ids.size(); i += CHUNK) {
            for (AprsHistoryDao.Frame frame : database.aprsHistoryDao()
                    .frames(ids.subList(i, Math.min(ids.size(), i + CHUNK)))) {
                frames.put(frame.eventId, frame);
            }
        }
        Set<Long> simulated = new HashSet<>(database.aprsHistoryDao().simulatedIds());
        List<Heard> heard = new ArrayList<>(events.size());
        for (AprsEventEntity event : events) {
            Heard one = heard(AprsPersistenceMapper.toDomain(event), frames.get(event.id));
            heard.add(simulated.contains(event.id) ? new Heard(one.event, one.removed, one.symbol, true) : one);
        }
        return heard;
    }

    private static Heard heard(AprsEvent event, AprsHistoryDao.Frame frame) {
        InformationField payload = frame == null ? null : parse(frame);
        if (payload == null) return new Heard(event, false, null);
        APRSData object = payload.getAprsData(APRSTypes.T_OBJECT);
        PositionField position = null;
        boolean removed = false;
        if (object instanceof ObjectField) {
            removed = !((ObjectField) object).isLive();
            position = ((ObjectField) object).getPosition();
        } else if (payload.getAprsData(APRSTypes.T_POSITION) instanceof PositionField) {
            position = (PositionField) payload.getAprsData(APRSTypes.T_POSITION);
        }
        String symbol = null;
        if (position != null && position.getPosition() != null) {
            symbol = "" + position.getPosition().getSymbolTable() + position.getPosition().getSymbolCode();
        }
        return new Heard(event, removed, symbol);
    }

    private static InformationField parse(AprsHistoryDao.Frame frame) {
        try {
            APRSPacket packet = frame.rawTnc2 != null ? Parser.parse(frame.rawTnc2)
                : frame.rawAx25 != null ? Parser.parseAX25(frame.rawAx25) : null;
            return packet == null ? null : packet.getPayload();
        } catch (Exception e) {
            // What cannot be read stays on the map without a symbol. Its text is not logged.
            return null;
        }
    }
}
