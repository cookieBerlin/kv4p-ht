package com.vagell.kv4pht.radio;

import java.util.Locale;

/**
 * Who may transmit (ADR-0047). The rule stands in one place, so that no way onto the air can have
 * its own. Transmitting needs a callsign and must not have been switched off.
 */
public final class TransmitPermission {
    private TransmitPermission() {
    }

    public static boolean canSendOnAir(String callsign, boolean listenOnly) {
        return !listenOnly && !cleanCallsign(callsign).isEmpty();
    }

    /** Neither a callsign nor listen-only is chosen, so the app asks at its start. */
    public static boolean needsStationSetup(String callsign, boolean listenOnly) {
        return !listenOnly && cleanCallsign(callsign).isEmpty();
    }

    public static String cleanCallsign(String callsign) {
        return callsign == null ? "" : callsign.trim().toUpperCase(Locale.ROOT);
    }
}
