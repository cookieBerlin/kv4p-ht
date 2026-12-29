package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Distance and direction to a station (ADR-0053). */
public class StationDistanceTest {
    @Test public void theDistanceFollowsTheGreatCircle() {
        assertEquals(111_195, StationDistance.meters(0, 0, 1, 0), 1);
        assertEquals(0, StationDistance.meters(1, 2, 1, 2), 0.001);
    }

    @Test public void theDirectionIsOneOfEight() {
        assertEquals(Integer.valueOf(0), StationDistance.compassPoint(0, 0, 1, 0));
        assertEquals(Integer.valueOf(1), StationDistance.compassPoint(0, 0, 1, 1));
        assertEquals(Integer.valueOf(2), StationDistance.compassPoint(0, 0, 0, 1));
        assertEquals(Integer.valueOf(4), StationDistance.compassPoint(0, 0, -1, 0));
        assertEquals(Integer.valueOf(6), StationDistance.compassPoint(0, 0, 0, -1));
        assertEquals(Integer.valueOf(0), StationDistance.compassPoint(0, 0, 1, -0.1));
    }

    @Test public void aVeryNearStationHasNoDirection() {
        assertNull(StationDistance.compassPoint(0, 0, 0.0005, 0));
    }
}
