/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2026 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.vagell.kv4pht.data.AprsPositions;
import com.vagell.kv4pht.data.ChannelMemory;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;

/** Which memories and stations are on the map, in which order, and what it shows first. */
public class MapContentTest {
    private static final double[] HERE = {49, -72};
    private static final double DEGREE = 111_195;
    private static final long MINUTE = 60_000L;
    private static final long NOW = 1_000 * MINUTE;

    static ChannelMemory memory(String name, String frequency, String kind, Double latitude, Double longitude) {
        ChannelMemory memory = new ChannelMemory();
        memory.name = name;
        memory.frequency = frequency;
        memory.kind = kind;
        memory.latitude = latitude;
        memory.longitude = longitude;
        return memory;
    }

    private static final ChannelMemory NEAR =
        memory("Near repeater", "145.6000", ChannelMemory.KIND_REPEATER, 49.1, -72.0);
    private static final ChannelMemory FAR =
        memory("Far repeater", "145.7000", ChannelMemory.KIND_REPEATER, 50.0, -72.0);
    private static final ChannelMemory BEACON =
        memory("Beacon", "144.4900", ChannelMemory.KIND_BEACON, 49.0, -71.0);
    private static final ChannelMemory MEETING =
        memory("Meeting", "145.5000", ChannelMemory.KIND_FREQUENCY, 48.5, -72.0);
    private static final ChannelMemory UHF =
        memory("UHF repeater", "439.1000", ChannelMemory.KIND_REPEATER, 49.2, -72.0);
    private static final ChannelMemory SIX =
        memory("6 m repeater", "50.5000", ChannelMemory.KIND_REPEATER, 49.3, -72.0);

    private static final MapOptions DEFAULTS = MapOptions.of(new java.util.HashMap<>());

    private static List<String> names(List<MapContent.Point> points) {
        return points.stream().map(point -> point.memory.name).collect(Collectors.toList());
    }

    private static List<MapContent.Point> points(MapOptions options, MapContent.Module radio, double[] own,
                                                 ChannelMemory... memories) {
        return MapContent.points(Arrays.asList(memories), options, radio, own, null);
    }

    @Test public void onlyMemoriesWithBothCoordinatesOnTheLayersThatAreOn() {
        ChannelMemory nowhere = memory("Nowhere", "145.5500", ChannelMemory.KIND_REPEATER, null, null);
        ChannelMemory half = memory("Half", "145.5500", ChannelMemory.KIND_REPEATER, 49.0, null);
        ChannelMemory broken = memory("Broken", "145.5500", ChannelMemory.KIND_REPEATER, Double.NaN, -72.0);
        assertEquals(Arrays.asList("Near repeater", "Beacon"),
            names(points(DEFAULTS, null, null, MEETING, NEAR, nowhere, half, broken, BEACON)));
        assertEquals(Arrays.asList("Meeting"), names(points(
            DEFAULTS.withLayers(EnumSet.of(MapOptions.Layer.FREQUENCIES)), null, null, MEETING, NEAR)));
    }

    @Test public void theBandChoosesByTheModuleThatReceives() {
        assertEquals(Arrays.asList("Near repeater", "UHF repeater"),
            names(points(DEFAULTS, null, null, NEAR, UHF, SIX)));
        assertEquals(Arrays.asList("Near repeater"),
            names(points(DEFAULTS, MapContent.Module.VHF, null, NEAR, UHF, SIX)));
        assertEquals(Arrays.asList("UHF repeater"),
            names(points(DEFAULTS, MapContent.Module.UHF, null, NEAR, UHF, SIX)));
        assertEquals(Arrays.asList("Near repeater"), names(points(
            DEFAULTS.withBand(MapOptions.Band.TWO_METRES), MapContent.Module.UHF, null, NEAR, UHF, SIX)));
        assertEquals(Arrays.asList("UHF repeater"), names(points(
            DEFAULTS.withBand(MapOptions.Band.SEVENTY_CENTIMETRES), null, null, NEAR, UHF, SIX)));
        List<MapContent.Point> all = points(DEFAULTS.withBand(MapOptions.Band.ALL), null, null, NEAR, UHF, SIX);
        assertEquals(Arrays.asList(MapContent.Module.VHF, MapContent.Module.UHF, null),
            all.stream().map(point -> point.module).collect(Collectors.toList()));
    }

    @Test public void theNearestComesFirstWithDistanceAndDirection() {
        List<MapContent.Point> without = points(DEFAULTS, null, null, FAR, NEAR);
        assertEquals(Arrays.asList("Far repeater", "Near repeater"), names(without));
        assertNull(without.get(0).distance);
        assertNull(without.get(0).direction);
        List<MapContent.Point> with = points(DEFAULTS, null, HERE, FAR, BEACON, NEAR);
        assertEquals(Arrays.asList("Near repeater", "Beacon", "Far repeater"), names(with));
        assertEquals(DEGREE, with.get(2).distance, 10);
        assertEquals(Integer.valueOf(0), with.get(2).direction);
    }

    @Test public void tunableOnlyWithARadioThatReceivesIt() {
        assertFalse(points(DEFAULTS, null, null, NEAR).get(0).tunable);
        List<MapContent.Point> points = MapContent.points(Arrays.asList(NEAR, UHF),
            DEFAULTS.withBand(MapOptions.Band.ALL), MapContent.Module.VHF, null, new float[] {134f, 174f});
        assertTrue(points.get(0).tunable);
        assertFalse(points.get(1).tunable);
    }

    static AprsPositions.Heard heard(String from, int type, String object, double latitude, double longitude,
                                     long minutesAgo) {
        AprsEvent event = AprsEvent.builder().type(type).fromCallsign(from).objectName(object)
            .positionLat(latitude).positionLong(longitude).lastSeenMs(NOW - minutesAgo * MINUTE).build();
        return new AprsPositions.Heard(event, false, null);
    }

    private static AprsPositions.Heard station(String from, double latitude, long minutesAgo) {
        return heard(from, AprsEvent.POSITION_TYPE, null, latitude, -72, minutesAgo);
    }

    private static List<String> ids(List<MapContent.Station> stations) {
        return stations.stream().map(station -> station.id).collect(Collectors.toList());
    }

    private static List<MapContent.Station> stations(MapOptions options, double[] own,
                                                     AprsPositions.Heard... heard) {
        return MapContent.stations(Arrays.asList(heard), options, true, "N0CALL", own, NOW);
    }

    @Test public void eachStationIsAtItsLastPosition() {
        List<MapContent.Station> stations = stations(DEFAULTS, null,
            station("N1CALL", 49.1, 10), station("N2CALL", 49.2, 5), station("N1CALL", 49.3, 1));
        assertEquals(Arrays.asList("N1CALL", "N2CALL"), ids(stations));
        assertEquals(49.3, stations.get(0).latitude, 0);
    }

    @Test public void packetsWithoutAPositionOrOfAnotherTypeStayOff() {
        assertTrue(stations(DEFAULTS, null,
            heard("N1CALL", AprsEvent.STATUS_TYPE, null, 49, -72, 1),
            heard("N2CALL", AprsEvent.MESSAGE_TYPE, null, 49, -72, 1),
            heard("N3CALL", AprsEvent.POSITION_TYPE, null, 0, 0, 1)).isEmpty());
        assertEquals(1, stations(DEFAULTS, null,
            heard("N1CALL", AprsEvent.WEATHER_TYPE, null, 49, -72, 1)).size());
    }

    @Test public void anObjectStandsForItselfAndGoesOnceRemoved() {
        AprsPositions.Heard sender = station("N1CALL", 49.1, 10);
        AprsPositions.Heard object = heard("N1CALL", AprsEvent.OBJECT_TYPE, "OBJECT   ", 49.2, -72, 5);
        assertEquals(Arrays.asList("OBJECT", "N1CALL"), ids(stations(DEFAULTS, null, sender, object)));
        AprsPositions.Heard removed = new AprsPositions.Heard(
            heard("N1CALL", AprsEvent.OBJECT_TYPE, "OBJECT   ", 49.2, -72, 1).event, true, null);
        assertEquals(Arrays.asList("N1CALL"), ids(stations(DEFAULTS, null, sender, object, removed)));
    }

    @Test public void onlyWhatWasHeardWithinTheWindow() {
        AprsPositions.Heard old = station("N1CALL", 49.1, 20);
        assertTrue(stations(DEFAULTS.withWindow(MapOptions.Window.QUARTER_HOUR), null, old).isEmpty());
        assertEquals(1, stations(DEFAULTS, null, old).size());
        AprsPositions.Heard ancient = station("N1CALL", 49.1, 3 * 24 * 60);
        assertTrue(stations(DEFAULTS.withWindow(MapOptions.Window.DAY), null, ancient).isEmpty());
        assertEquals(1, stations(DEFAULTS.withWindow(MapOptions.Window.ALL), null, ancient).size());
    }

    @Test public void noStationsWithoutAprsOrWithTheLayerOff() {
        AprsPositions.Heard one = station("N1CALL", 49.1, 1);
        assertTrue(stations(DEFAULTS.withLayers(EnumSet.of(MapOptions.Layer.REPEATERS)), null, one).isEmpty());
        assertTrue(MapContent.stations(Arrays.asList(one), DEFAULTS, false, "N0CALL", null, NOW).isEmpty());
    }

    @Test public void theNearestStationFirstAndOurOwnLastWithoutDistance() {
        AprsPositions.Heard near = station("N1CALL", 49.1, 9);
        AprsPositions.Heard far = station("N2CALL", 49.5, 5);
        AprsPositions.Heard own = station("N0CALL", 49.0, 1);
        assertEquals(Arrays.asList("N0CALL", "N2CALL", "N1CALL"), ids(stations(DEFAULTS, null, near, far, own)));
        List<MapContent.Station> stations = stations(DEFAULTS, HERE, own, far, near);
        assertEquals(Arrays.asList("N1CALL", "N2CALL", "N0CALL"), ids(stations));
        assertNull(stations.get(2).distance);
        assertEquals(DEGREE / 10, stations.get(0).distance, 10);
    }

    @Test public void aChatIsOfferedForAStationButNotForAnObjectOrOurOwn() {
        List<MapContent.Station> stations = stations(DEFAULTS, null,
            station("N1CALL", 49.1, 3), station("N0CALL", 49.1, 2),
            heard("N2CALL", AprsEvent.OBJECT_TYPE, "OBJECT", 49.2, -72, 1));
        List<String> chats = new ArrayList<>();
        for (MapContent.Station station : stations) {
            if (MapContent.offersChat(station, "n0call")) chats.add(station.id);
        }
        assertEquals(Arrays.asList("N1CALL"), chats);
    }

    @Test public void theFrameHoldsAllPlacesWithAMargin() {
        assertNull(MapContent.Frame.around(new ArrayList<>()));
        MapContent.Frame one = MapContent.Frame.around(Arrays.asList(HERE));
        assertEquals(49 - MapContent.Frame.SMALLEST / 2, one.south, 1e-9);
        assertEquals(49 + MapContent.Frame.SMALLEST / 2, one.north, 1e-9);
        assertEquals(-72 - MapContent.Frame.SMALLEST / 2, one.west, 1e-9);
        MapContent.Frame two = MapContent.Frame.around(
            Arrays.asList(new double[] {48, -73}, new double[] {50, -71}));
        assertEquals(47.5, two.south, 1e-9);
        assertEquals(50.5, two.north, 1e-9);
        assertEquals(-73.5, two.west, 1e-9);
        assertEquals(-70.5, two.east, 1e-9);
        MapContent.Frame world = MapContent.Frame.around(
            Arrays.asList(new double[] {-89, -179}, new double[] {89, 179}));
        assertEquals(-85, world.south, 1e-9);
        assertEquals(180, world.east, 1e-9);
    }

    private static void assertDrawable(double[]... places) {
        MapContent.Frame frame = MapContent.Frame.around(Arrays.asList(places));
        String bounds = frame.south + " " + frame.west + " " + frame.north + " " + frame.east;
        assertTrue(bounds, frame.south >= -85 && frame.south < frame.north && frame.north <= 85);
        assertTrue(bounds, frame.west >= -180 && frame.west < frame.east && frame.east <= 180);
    }

    /** The library refuses bounds whose north is not above their south. */
    @Test public void theFrameStaysDrawableAtThePolesTheDateLineAndForOnePlace() {
        assertDrawable(new double[] {89, 10});
        assertDrawable(new double[] {-89, 10});
        assertDrawable(new double[] {90, 180}, new double[] {86, 180});
        assertDrawable(new double[] {-90, -180});
        assertDrawable(new double[] {89, 0}, new double[] {-89, 0});
        assertDrawable(new double[] {10, 179.9}, new double[] {10, -179.9});
        assertDrawable(new double[] {49, -72});
        assertDrawable(new double[] {49, -72}, new double[] {49, -72});
    }

    @Test public void aPlaceThatIsNoNumberFramesNothing() {
        assertNull(MapContent.Frame.around(Arrays.asList(new double[] {Double.NaN, 0})));
        assertDrawable(new double[] {Double.NaN, 0}, new double[] {1, Double.POSITIVE_INFINITY}, new double[] {1, 2});
    }

    /** The controls float over the map: the outermost markers and their names must not end up behind them. */
    @Test public void theFramingKeepsClearOfTheControlsAndNames() {
        MapContent.Insets upright = MapContent.Insets.of(false, 360, 700);
        assertTrue(upright.top >= 52 + 16);
        assertTrue(upright.bottom >= 20 + 3 * 56 + 34);
        assertTrue(upright.left >= 70 && upright.right >= 70);
        MapContent.Insets low = MapContent.Insets.of(true, 640, 360);
        assertTrue(low.bottom >= 20 + 56 + 34);
        MapContent.Insets tiny = MapContent.Insets.of(false, 200, 200);
        assertTrue(tiny.left + tiny.right <= 120 && tiny.top + tiny.bottom <= 120);
        assertTrue(tiny.top > 0 && tiny.bottom > 0);
    }

    /** Across the date line the library counts on past 180 or below -180. */
    @Test public void whatIsInViewIsComparedAroundTheWorld() {
        MapContent.Frame east = MapContent.Frame.shown(-10, 170, 10, 190);
        assertTrue(east.contains(0, -175));
        assertTrue(east.contains(0, 175));
        assertFalse(east.contains(0, -160));
        assertFalse(east.contains(0, 160));
        MapContent.Frame west = MapContent.Frame.shown(-10, -190, 10, -170);
        assertTrue(west.contains(0, 175));
        assertTrue(west.contains(0, -175));
        assertFalse(west.contains(0, 160));
        MapContent.Frame world = MapContent.Frame.shown(-10, -250, 10, 250);
        assertTrue(world.contains(0, 0));
        assertTrue(world.contains(0, -180));
        MapContent.Frame normal = MapContent.Frame.shown(40, -80, 50, -70);
        assertTrue(normal.contains(45, -75));
        assertFalse(normal.contains(45, -60));
        assertFalse(normal.contains(60, -75));
        // The margin for a short pan reaches across the line too.
        assertTrue(MapContent.Frame.shown(-10, 160, 10, 178).widened().contains(0, -179));
    }
}
