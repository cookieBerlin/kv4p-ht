package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;

import java.util.Locale;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The units of the APRS list (ADR-0055). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class AprsUnitsTest {
    @Test public void metricAndImperialDoNotAskTheRegion() {
        assertEquals("20 °C", AprsUnits.METRIC.temperature(68, Locale.US));
        assertEquals("68 °F", AprsUnits.IMPERIAL.temperature(68, Locale.GERMANY));
        assertEquals("16 km/h", AprsUnits.METRIC.speed(10, Locale.US));
        assertEquals("10 mph", AprsUnits.IMPERIAL.speed(10, Locale.GERMANY));
        assertEquals("12,3 km", AprsUnits.METRIC.distance(12_345, Locale.GERMANY));
        assertEquals("1 mi", AprsUnits.IMPERIAL.distance(1609.344, Locale.GERMANY));
        assertEquals("25.4 mm", AprsUnits.METRIC.rain(1, Locale.US));
        assertEquals("2.5 cm", AprsUnits.METRIC.snow(1, Locale.US));
        assertEquals("1 in", AprsUnits.IMPERIAL.snow(1, Locale.GERMANY));
    }

    @Test public void theSystemGoesByTheRegionWhereBritainMixes() {
        assertEquals("68 °F", AprsUnits.SYSTEM.temperature(68, Locale.US));
        assertEquals("20 °C", AprsUnits.SYSTEM.temperature(68, Locale.UK));
        assertEquals("10 mph", AprsUnits.SYSTEM.speed(10, Locale.UK));
        assertEquals("25.4 mm", AprsUnits.SYSTEM.rain(1, Locale.UK));
        assertEquals("16 km/h", AprsUnits.SYSTEM.speed(10, Locale.GERMANY));
    }

    @Test public void theStoredChoiceIsReadBack() {
        assertEquals(AprsUnits.IMPERIAL, AprsUnits.of("imperial"));
        assertEquals(AprsUnits.SYSTEM, AprsUnits.of(null));
        assertEquals(AprsUnits.SYSTEM, AprsUnits.of("?"));
    }
}
