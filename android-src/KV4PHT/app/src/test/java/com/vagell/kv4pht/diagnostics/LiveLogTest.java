package com.vagell.kv4pht.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class LiveLogTest {
    private final LiveLog log = new LiveLog();

    private static String line(char level, String category, String message) {
        return "2026-01-20 12:00:00 " + level + " " + category + ": " + message;
    }

    @Test public void itHoldsAtMostTwoThousandLines() {
        for (int i = 0; i < 2_100; i++) log.add(line('I', "app", "n" + i));

        List<String> shown = log.shown();
        assertEquals(2_000, shown.size());
        assertTrue(shown.get(0).endsWith("n100"));
    }

    @Test public void itFiltersByLevelCategoryAndText() {
        log.add(line('D', "radio", "packet"));
        log.add(line('I', "aprs", "Beacon"));
        log.add(line('E', "radio", "broke"));
        assertFalse(log.isFiltered());

        log.filter(LogLevel.WARNING, "", "");
        assertEquals(1, log.shown().size());
        log.filter(LogLevel.DETAIL, "radio", "");
        assertEquals(2, log.shown().size());
        log.filter(LogLevel.DETAIL, "", "beacon");
        assertEquals(1, log.shown().size());
        assertTrue(log.isFiltered());
        assertEquals(java.util.Set.of("radio", "aprs"), log.categories());
    }
}
