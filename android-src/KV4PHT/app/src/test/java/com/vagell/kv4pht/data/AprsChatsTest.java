package com.vagell.kv4pht.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.dkaukov.aprs.AprsEvent;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class AprsChatsTest {
    private static AprsEvent message(long id, String from, String to, long at) {
        return AprsEvent.builder().id(id).type(AprsEvent.MESSAGE_TYPE).fromCallsign(from).toCallsign(to)
            .body("m" + id).firstSeenMs(at).build();
    }

    private static final List<AprsEvent> MESSAGES = Arrays.asList(
        message(1, "N2CALL-7", "N0CALL", 10),
        message(2, "N0CALL-5", "N2CALL-7", 20),
        message(3, "N4CALL", "N0CALL-9", 30),
        message(4, "N0CALL", "BLN1CQ", 40),
        message(5, "N6CALL", "N8CALL", 50),
        message(6, "N2CALL-7", "N0CALL", 60));

    @Test public void oneChatPerStationWithItsSsidNewestFirst() {
        List<AprsChats.Chat> chats = AprsChats.of(MESSAGES, Collections.emptySet(), "n0call", Collections.emptyMap(), 0);
        assertEquals(2, chats.size());
        assertEquals("N2CALL-7", chats.get(0).peer);
        assertEquals(3, chats.get(0).messages.size());
        assertEquals("m6", chats.get(0).last().getBody());
        assertEquals("N4CALL", chats.get(1).peer);
    }

    @Test public void unreadIsWhatCameAfterTheChatWasRead() {
        Map<String, Long> read = new HashMap<>();
        read.put("N2CALL-7", 10L);
        List<AprsChats.Chat> chats = AprsChats.of(MESSAGES, Collections.emptySet(), "N0CALL", read, 0);
        assertEquals(1, chats.get(0).unread);
        assertEquals(1, chats.get(1).unread);
        assertEquals(2, AprsChats.unread(chats));
        // What was there before chats existed is not news.
        assertEquals(0, AprsChats.of(MESSAGES, Collections.emptySet(), "N0CALL", Collections.emptyMap(), 100)
            .get(1).unread);
    }

    @Test public void aMessageSentAgainLeavesTheChat() {
        List<AprsChats.Chat> chats = AprsChats.of(MESSAGES, Collections.singleton(2L), "N0CALL",
            Collections.emptyMap(), 0);
        assertEquals(2, chats.get(0).messages.size());
        // It still goes when the chat is deleted.
        assertEquals(Arrays.asList(1L, 2L, 6L), AprsChats.ids(MESSAGES, "N0CALL", "N2CALL-7"));
    }

    @Test public void noCallsignNoChats() {
        assertTrue(AprsChats.of(MESSAGES, Collections.emptySet(), "", Collections.emptyMap(), 0).isEmpty());
    }

    @Test public void theLimitLeavesRoomForTheNumberAnAcknowledgementNeeds() {
        assertEquals(61, AprsChats.textLimit("N2CALL-7"));
        assertEquals(67, AprsChats.textLimit("BLN1CQ"));
    }

    @Test public void aNewChatNeedsAStationsCallsign() {
        assertTrue(AprsChats.isCallsign("n2call-7"));
        assertFalse(AprsChats.isCallsign("BLN1CQ"));
        assertFalse(AprsChats.isCallsign("N2"));
        assertFalse(AprsChats.isCallsign("N2CALL-123"));
    }
}
