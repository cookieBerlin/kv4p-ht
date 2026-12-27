package com.vagell.kv4pht.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TrafficCounterTest {
    @Test public void itSumsUpOnceAMinute() {
        TrafficCounter counter = new TrafficCounter();
        assertNull(counter.count("RX_AUDIO", 0));
        assertNull(counter.count("RX_AUDIO", 30_000));
        assertEquals("last minute: DEVICE_STATE 1, RX_AUDIO 2", counter.count("DEVICE_STATE", 60_000));
        assertNull(counter.count("RX_AUDIO", 61_000));
    }
}
