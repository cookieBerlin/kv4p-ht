package com.vagell.kv4pht.data;

import io.github.dkaukov.aprs.AprsEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * The stored packets as the list shows them (ADR-0057): what is kept, what is found, what goes. All
 * calls read the database, so none belongs on the main thread.
 */
public class AprsHistory {
    private BooleanSupplier simulating = () -> false;
    private static final long DAY_MS = 24 * 60 * 60_000L;
    /** SQLite takes no more values than this in one statement. */
    private static final int CHUNK = 500;

    public static final class Page {
        /** Oldest first, as the list shows them. */
        public final List<AprsFeedRow> rows;
        public final boolean hasMore;

        Page(List<AprsFeedRow> rows, boolean hasMore) {
            this.rows = rows;
            this.hasMore = hasMore;
        }
    }

    public static final class Exported {
        public final AprsEvent event;
        /** The newest packet of the event as a line of text, or null. */
        public final String rawLine;

        public Exported(AprsEvent event, String rawLine) {
            this.event = event;
            this.rawLine = rawLine;
        }
    }

    private final AppDatabase database;
    private final LongSupplier clock;

    public AprsHistory(AppDatabase database) {
        this(database, System::currentTimeMillis);
    }

    AprsHistory(AppDatabase database, LongSupplier clock) {
        this.database = database;
        this.clock = clock;
    }

    private String setting(String key) {
        AppSetting setting = database.appSettingDao().getByName(key);
        return setting == null ? null : setting.value;
    }

    private AprsHistorySettings settings() {
        Map<String, String> values = new HashMap<>();
        for (String key : new String[] {AppSetting.SETTING_APRS_KEEP_PACKETS, AppSetting.SETTING_APRS_KEEP_INTERNET,
            AppSetting.SETTING_APRS_KEEP_DAYS, AppSetting.SETTING_APRS_KEEP_MESSAGES_DAYS}) {
            String value = setting(key);
            if (value != null) values.put(key, value);
        }
        return AprsHistorySettings.of(values);
    }

    private String ownCallsign() {
        return AprsCallsigns.clean(setting(AppSetting.SETTING_CALLSIGN));
    }

    private boolean shouldKeep(AprsEvent event) {
        AprsHistorySettings settings = settings();
        // Messages to or from this station stay, wherever they came from.
        return settings.keepPackets && (!event.isInternetOnly() || settings.keepInternetPackets
            || (event.getType() == AprsEvent.MESSAGE_TYPE
                && AprsCallsigns.isMessageOf(event.getFromCallsign(), event.getToCallsign(), ownCallsign())));
    }

    /** For an event just inserted. */
    void onInsert(AprsEvent event, long id) {
        boolean unkept = !shouldKeep(event);
        // What comes from APRS-IS is real, whatever the radio is.
        boolean madeUp = simulating.getAsBoolean() && !event.isInternetOnly();
        if (!unkept && !madeUp) return;
        AprsEventFlags flags = new AprsEventFlags();
        flags.eventId = id;
        flags.unkept = unkept;
        flags.simulated = madeUp;
        database.aprsHistoryDao().save(flags);
    }

    /** For an event written again: what was not to be stored may be by now. */
    void onPersisted(AprsEvent event) {
        AprsEventFlags flags = database.aprsHistoryDao().flags(event.getId());
        if (flags != null && flags.unkept && shouldKeep(event)) {
            flags.unkept = false;
            database.aprsHistoryDao().save(flags);
        }
    }

    public Page page(AprsListFilter filter, String own, int limit) {
        List<AprsHistoryRow> found = find(filter, own, limit + 1);
        boolean hasMore = found.size() > limit;
        List<AprsFeedRow> rows = new ArrayList<>();
        for (int i = Math.min(found.size(), limit) - 1; i >= 0; i--) {
            AprsFeedRow row = AprsFeedRow.fromRoom(found.get(i));
            row.stored = found.get(i).stored;
            row.simulated = found.get(i).simulated;
            rows.add(row);
        }
        return new Page(rows, hasMore);
    }

    private List<AprsHistoryRow> find(AprsListFilter filter, String own, int limit) {
        List<Integer> types = new ArrayList<>(filter.types);
        return database.aprsHistoryDao().page(filter.term(), filter.forMe, AprsEvent.MESSAGE_TYPE,
            AprsCallsigns.base(own), types.isEmpty(), types, limit);
    }

    /** All that the filter lets through, oldest first. */
    public List<Exported> export(AprsListFilter filter, String own) {
        Map<Long, String> raw = new HashMap<>();
        for (AprsHistoryDao.Raw packet : database.aprsHistoryDao().rawPackets()) {
            raw.put(packet.eventId, packet.rawTnc2);
        }
        List<Exported> exported = new ArrayList<>();
        List<AprsHistoryRow> found = find(filter, own, -1);
        for (int i = found.size() - 1; i >= 0; i--) {
            AprsEvent event = AprsPersistenceMapper.toDomain(found.get(i).event);
            exported.add(new Exported(event, raw.get(event.getId())));
        }
        return exported;
    }

    /** What was not to be stored goes with the app, and what is too old with it. */
    public void startSession() {
        delete(database.aprsHistoryDao().unkeptIds());
        prune();
    }

    /** Removes what is older than its time; true if anything went. */
    public boolean prune() {
        AprsHistorySettings settings = settings();
        long now = clock.getAsLong();
        long packets = settings.packetDays == 0 ? Long.MIN_VALUE : now - settings.packetDays * DAY_MS;
        long messages = settings.messageDays == 0 ? Long.MIN_VALUE : now - settings.messageDays * DAY_MS;
        String own = ownCallsign();
        List<Long> expired = new ArrayList<>();
        for (AprsHistoryDao.Aged event : database.aprsHistoryDao()
                .olderThan(Math.max(packets, messages), AprsEvent.DELIVERY_PENDING)) {
            boolean chat = event.type == AprsEvent.MESSAGE_TYPE && !event.resent
                && AprsCallsigns.chatPeer(event.fromCallsign, event.toCallsign, own) != null;
            if (event.lastSeenMs < (chat ? messages : packets)) {
                expired.add(event.id);
            }
        }
        database.aprsHistoryDao().deleteLoosePackets(packets);
        delete(expired);
        return !expired.isEmpty();
    }

    /** All messages from or to this station, oldest first. */
    public List<AprsEvent> messages(String own) {
        List<AprsEvent> messages = new ArrayList<>();
        String base = AprsCallsigns.base(own);
        if (base.isEmpty()) return messages;
        for (AprsEventEntity entity : database.aprsHistoryDao().messages(AprsEvent.MESSAGE_TYPE, base)) {
            messages.add(AprsPersistenceMapper.toDomain(entity));
        }
        return messages;
    }

    /** Says, on the writing thread, whether what is inserted now comes from the simulator. */
    public void markSimulatedWhile(BooleanSupplier supplier) {
        simulating = supplier;
    }

    public Set<Long> simulatedIds() {
        return new HashSet<>(database.aprsHistoryDao().simulatedIds());
    }

    public Set<Long> resentIds() {
        return new HashSet<>(database.aprsHistoryDao().resentIds());
    }

    /** A message that was sent again leaves its chat and stays in the list. */
    public void markResent(long id) {
        AprsEventFlags flags = database.aprsHistoryDao().flags(id);
        if (flags == null) {
            flags = new AprsEventFlags();
            flags.eventId = id;
        }
        flags.resent = true;
        database.aprsHistoryDao().save(flags);
    }

    public void delete(List<Long> ids) {
        if (ids.isEmpty()) return;
        database.runInTransaction(() -> {
            for (int i = 0; i < ids.size(); i += CHUNK) {
                List<Long> chunk = ids.subList(i, Math.min(ids.size(), i + CHUNK));
                database.aprsHistoryDao().deletePackets(chunk);
                database.aprsHistoryDao().deleteEvents(chunk);
            }
        });
    }

    public List<Long> allIds() {
        return Collections.unmodifiableList(database.aprsHistoryDao().allIds());
    }

    public void deleteAll() {
        delete(allIds());
        database.aprsHistoryDao().deleteLoosePackets(Long.MAX_VALUE);
    }

    public int storedCount() {
        return database.aprsHistoryDao().storedCount();
    }
}
