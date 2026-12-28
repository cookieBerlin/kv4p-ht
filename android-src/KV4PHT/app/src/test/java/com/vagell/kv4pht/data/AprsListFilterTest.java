package com.vagell.kv4pht.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.dkaukov.aprs.AprsEvent;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.Test;

public class AprsListFilterTest {
    @Test public void aFilterWithNothingChosenIsEmpty() {
        assertTrue(AprsListFilter.NONE.isEmpty());
        assertTrue(new AprsListFilter("  ", Collections.emptySet(), false).isEmpty());
        assertFalse(new AprsListFilter("", Collections.emptySet(), true).isEmpty());
    }

    @Test public void theSearchIgnoresCaseAndSpacesAround() {
        assertEquals("N0CA", new AprsListFilter(" n0ca ", Collections.emptySet(), false).term());
    }

    @Test public void itIsStoredAndReadBack() {
        AprsListFilter filter = new AprsListFilter("n0;call",
            new HashSet<>(Arrays.asList(AprsEvent.WEATHER_TYPE, AprsEvent.MESSAGE_TYPE)), true);
        assertEquals(filter, AprsListFilter.decode(filter.encode()));
        assertEquals(AprsListFilter.NONE, AprsListFilter.decode(null));
        assertEquals(AprsListFilter.NONE, AprsListFilter.decode("nonsense"));
    }
}
