package com.vagell.kv4pht.data;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import lombok.EqualsAndHashCode;

/** What the packet list looks for (ADR-0057): remembered on this device. */
@EqualsAndHashCode
public final class AprsListFilter {
    public static final AprsListFilter NONE = new AprsListFilter("", Collections.emptySet(), false);

    /** Found in the sender or the recipient, in any case. */
    public final String callsign;
    /** Event types; none means all. */
    public final Set<Integer> types;
    /** Only messages from or to this station, with any SSID; the types wait while it is on. */
    public final boolean forMe;

    public AprsListFilter(String callsign, Set<Integer> types, boolean forMe) {
        this.callsign = callsign == null ? "" : callsign;
        this.types = Collections.unmodifiableSet(new TreeSet<>(types));
        this.forMe = forMe;
    }

    /** The callsign as it is looked for. */
    public String term() {
        return AprsCallsigns.clean(callsign);
    }

    public boolean isEmpty() {
        return term().isEmpty() && types.isEmpty() && !forMe;
    }

    public String encode() {
        StringBuilder chosen = new StringBuilder();
        for (int type : types) {
            chosen.append(chosen.length() == 0 ? "" : ",").append(type);
        }
        // The callsign comes last, as it is free text.
        return (forMe ? "1" : "0") + ';' + chosen + ';' + callsign;
    }

    public static AprsListFilter decode(String stored) {
        String[] parts = stored == null ? new String[0] : stored.split(";", 3);
        if (parts.length < 3) {
            return NONE;
        }
        Set<Integer> types = new TreeSet<>();
        for (String type : parts[1].split(",")) {
            if (type.matches("\\d{1,3}")) {
                types.add(Integer.parseInt(type));
            }
        }
        return new AprsListFilter(parts[2], types, "1".equals(parts[0]));
    }
}
