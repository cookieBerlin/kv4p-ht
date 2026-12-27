package com.vagell.kv4pht.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Who a message is from and for, as the Apple app decides it (ADR-0058, ADR-0061). */
public class AprsCallsignsTest {
    @Test public void theBaseCallsignHasNoSsid() {
        assertEquals("N0CALL", AprsCallsigns.base(" n0call-7 "));
        assertEquals("", AprsCallsigns.base(null));
    }

    @Test public void aMessageOfThisStationHasItOnEitherSideWithAnySsid() {
        assertTrue(AprsCallsigns.isMessageOf("N0CALL-7", "N2CALL", "n0call"));
        assertTrue(AprsCallsigns.isMessageOf("N2CALL", "N0CALL-9", "N0CALL-1"));
        assertFalse(AprsCallsigns.isMessageOf("N2CALL", "N4CALL", "N0CALL"));
        assertFalse(AprsCallsigns.isMessageOf("N2CALL", "N0CALL", ""));
    }

    @Test public void aMessageToThisStationIsNotItsOwnButMayComeFromAnotherSsid() {
        assertTrue(AprsCallsigns.isMessageTo("N2CALL", "N0CALL-7", "N0CALL"));
        assertTrue(AprsCallsigns.isMessageTo("N0CALL-5", "N0CALL-7", "N0CALL-7"));
        assertFalse(AprsCallsigns.isMessageTo("N0CALL-7", "N0CALL-5", "N0CALL-7"));
        assertFalse(AprsCallsigns.isMessageTo("N2CALL", "BLN1CQ", "N0CALL"));
        assertFalse(AprsCallsigns.isMessageTo("N2CALL", null, "N0CALL"));
    }

    @Test public void theChatIsWithTheOtherStationAndItsSsid() {
        assertEquals("N2CALL-5", AprsCallsigns.chatPeer("N2CALL-5", "N0CALL", "N0CALL"));
        assertEquals("N2CALL", AprsCallsigns.chatPeer("N0CALL-7", "n2call", "N0CALL-7"));
        assertEquals("N0CALL-5", AprsCallsigns.chatPeer("N0CALL-5", "N0CALL-7", "N0CALL-7"));
        assertEquals("N0CALL-5", AprsCallsigns.chatPeer("N0CALL-7", "N0CALL-5", "N0CALL-7"));
    }

    @Test public void bulletinsAndOtherPeoplesMessagesHaveNoChat() {
        assertNull(AprsCallsigns.chatPeer("N0CALL", "BLN1CQ", "N0CALL"));
        assertNull(AprsCallsigns.chatPeer("N2CALL", "ALL", "N0CALL"));
        assertNull(AprsCallsigns.chatPeer("N2CALL", "N4CALL", "N0CALL"));
    }
}
