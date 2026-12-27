package com.vagell.kv4pht.data;

import io.github.dkaukov.aprs.AprsController;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The messages of the list as one chat per station (ADR-0061). */
public final class AprsChats {
    private static final Pattern CALLSIGN = Pattern.compile("[A-Z0-9]{3,6}(-[A-Z0-9]{1,2})?");
    /** A message that is to be acknowledged also carries its number. */
    private static final int ACKNOWLEDGED_LIMIT = 61;
    private static final int LIMIT = 67;

    public static final class Chat {
        public final String peer;
        /** Oldest first. */
        public final List<AprsEvent> messages = new ArrayList<>();
        public int unread;

        private Chat(String peer) {
            this.peer = peer;
        }

        public AprsEvent last() {
            return messages.get(messages.size() - 1);
        }
    }

    private AprsChats() { }

    /**
     * The chats, the one with the newest message first.
     *
     * @param events    message events, oldest first
     * @param resent    messages that were sent again and so left their chat
     * @param readUntil per peer the time of the newest message that was seen
     * @param baseline  what came before is read in any case
     */
    public static List<Chat> of(List<AprsEvent> events, Set<Long> resent, String own,
                                Map<String, Long> readUntil, long baseline) {
        Map<String, Chat> chats = new LinkedHashMap<>();
        for (AprsEvent event : events) {
            String peer = AprsCallsigns.chatPeer(event.getFromCallsign(), event.getToCallsign(), own);
            if (peer == null || resent.contains(event.getId())) continue;
            Chat chat = chats.computeIfAbsent(peer, Chat::new);
            chat.messages.add(event);
            Long read = readUntil.get(peer);
            if (AprsCallsigns.clean(event.getFromCallsign()).equals(peer)
                    && event.getFirstSeenMs() > Math.max(baseline, read == null ? 0 : read)) {
                chat.unread++;
            }
        }
        List<Chat> sorted = new ArrayList<>(chats.values());
        sorted.sort(Comparator.<Chat>comparingLong(chat -> chat.last().getFirstSeenMs()).reversed());
        return Collections.unmodifiableList(sorted);
    }

    public static int unread(List<Chat> chats) {
        int sum = 0;
        for (Chat chat : chats) sum += chat.unread;
        return sum;
    }

    /** All events of a chat, also the ones that were sent again. */
    public static List<Long> ids(List<AprsEvent> events, String own, String peer) {
        List<Long> ids = new ArrayList<>();
        for (AprsEvent event : events) {
            if (peer.equals(AprsCallsigns.chatPeer(event.getFromCallsign(), event.getToCallsign(), own))) {
                ids.add(event.getId());
            }
        }
        return ids;
    }

    public static int textLimit(String peer) {
        return AprsController.requiresAcknowledgement(AprsCallsigns.clean(peer)) ? ACKNOWLEDGED_LIMIT : LIMIT;
    }

    /** Whether a chat can be started with this. */
    public static boolean isCallsign(String text) {
        String callsign = AprsCallsigns.clean(text);
        return CALLSIGN.matcher(callsign).matches() && AprsController.requiresAcknowledgement(callsign);
    }
}
