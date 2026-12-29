package com.vagell.kv4pht.data;

import io.github.dkaukov.aprs.AprsController;
import java.util.Locale;

/** Who a message is from and for, as the Apple app decides it (ADR-0058, ADR-0061). */
public final class AprsCallsigns {
    private AprsCallsigns() { }

    public static String clean(String callsign) {
        return callsign == null ? "" : callsign.trim().toUpperCase(Locale.ROOT);
    }

    /** The callsign without its SSID, in upper case. */
    public static String base(String callsign) {
        String clean = clean(callsign);
        int dash = clean.indexOf('-');
        return dash < 0 ? clean : clean.substring(0, dash);
    }

    /** From or to this station, with any SSID. */
    public static boolean isMessageOf(String from, String to, String own) {
        String base = base(own);
        return !base.isEmpty() && (base.equals(base(from)) || base.equals(base(to)));
    }

    /** Meant for this station, with any SSID: not one to everyone, and not this station's own. */
    public static boolean isMessageTo(String from, String to, String own) {
        String base = base(own);
        return !base.isEmpty() && base.equals(base(to)) && !clean(from).equals(clean(own));
    }

    /**
     * The other station of a message to or from this one, with its SSID, as a reply must reach that
     * one; null for anything else, also for a message to everyone.
     */
    public static String chatPeer(String from, String to, String own) {
        if (to == null || !isMessageOf(from, to, own) || !AprsController.requiresAcknowledgement(clean(to))) {
            return null;
        }
        String sender = clean(from);
        return !sender.equals(clean(own)) && base(to).equals(base(own)) ? sender : clean(to);
    }
}
