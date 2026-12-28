package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TransmitPermissionTest {
    @Test public void onlyACallsignWithoutListenOnlyGoesOnAir() {
        assertTrue(TransmitPermission.canSendOnAir("N0CALL", false));
        assertFalse(TransmitPermission.canSendOnAir("N0CALL", true));
        assertFalse(TransmitPermission.canSendOnAir("", false));
        assertFalse(TransmitPermission.canSendOnAir("  ", false));
        assertFalse(TransmitPermission.canSendOnAir(null, false));
    }

    @Test public void theQuestionIsOpenWhileNeitherChoiceIsMade() {
        assertTrue(TransmitPermission.needsStationSetup("", false));
        assertTrue(TransmitPermission.needsStationSetup(null, false));
        assertFalse(TransmitPermission.needsStationSetup("", true));
        assertFalse(TransmitPermission.needsStationSetup("N0CALL", false));
    }

    @Test public void theCallsignIsCleanedOfSpacesAndCase() {
        assertEquals("N0CALL-7", TransmitPermission.cleanCallsign("  n0call-7 "));
        assertEquals("", TransmitPermission.cleanCallsign(null));
    }
}
