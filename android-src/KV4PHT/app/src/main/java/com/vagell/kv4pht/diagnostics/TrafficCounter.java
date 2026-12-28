package com.vagell.kv4pht.diagnostics;

import java.util.Map;
import java.util.TreeMap;

/** Counts packets by their kind and sums them up once a minute. */
public final class TrafficCounter {
    private static final long MINUTE_MS = 60_000;

    private final Map<String, Integer> counts = new TreeMap<>();
    private long since = -1;

    /** The summary when a minute is over, otherwise null. */
    public synchronized String count(String kind, long nowMs) {
        if (since < 0) {
            since = nowMs;
        }
        counts.merge(kind, 1, Integer::sum);
        if (nowMs - since < MINUTE_MS) {
            return null;
        }
        StringBuilder summary = new StringBuilder("last minute: ");
        String separator = "";
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            summary.append(separator).append(entry.getKey()).append(' ').append(entry.getValue());
            separator = ", ";
        }
        counts.clear();
        since = nowMs;
        return summary.toString();
    }
}
