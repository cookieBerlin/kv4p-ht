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

import com.vagell.kv4pht.data.AprsCallsigns;
import com.vagell.kv4pht.data.AprsPositions;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.memories.MemoryRules;
import com.vagell.kv4pht.memories.ModuleBands;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What is on the map: the memories and APRS stations, their order and distances, as in the Apple app. */
final class MapContent {
    /** The radio module that receives a frequency. */
    enum Module { VHF, UHF }

    /** A place and how far it is; distance and direction are null while our position is unknown. */
    static class Place {
        final double latitude;
        final double longitude;
        final Double distance;
        /** 0 is north, clockwise; null also for a very near place. */
        final Integer direction;

        private Place(double latitude, double longitude, double[] own) {
            this.latitude = latitude;
            this.longitude = longitude;
            distance = own == null ? null : StationDistance.meters(own[0], own[1], latitude, longitude);
            direction = own == null ? null : StationDistance.compassPoint(own[0], own[1], latitude, longitude);
        }
    }

    /** A memory on the map. */
    static final class Point extends Place {
        final ChannelMemory memory;
        /** Null for another band. */
        final Module module;
        /** The radio is connected and receives it. */
        final boolean tunable;

        private Point(ChannelMemory memory, Module module, boolean tunable, double[] own) {
            super(memory.latitude, memory.longitude, own);
            this.memory = memory;
            this.module = module;
            this.tunable = tunable;
        }
    }

    /** An APRS station or object at its last position. */
    static final class Station extends Place {
        /** The callsign, or the name of an object. */
        final String id;
        final AprsEvent event;
        final String symbol;
        final boolean simulated;

        private Station(String id, AprsPositions.Heard heard, double[] own) {
            super(heard.event.getPositionLat(), heard.event.getPositionLong(), own);
            this.id = id;
            event = heard.event;
            symbol = heard.symbol;
            simulated = heard.simulated;
        }

        /** What its marker says. */
        String label() {
            return event.getType() == AprsEvent.OBJECT_TYPE
                ? AprsObjectSummary.from(event.getObjectName(), event.getComment()).mapLabel
                : event.getFromCallsign();
        }
    }

    /** The part of the map shown first: all places with a margin, and a few kilometres around one. */
    static final class Frame {
        /** In degrees, about 5 km from north to south. */
        static final double SMALLEST = 0.05;
        /** The part of the span left free beyond the outermost places on each side. */
        private static final double MARGIN = 0.25;
        /** The map's projection ends here. */
        private static final double MAX_LATITUDE = 85;

        final double south;
        final double west;
        final double north;
        final double east;

        private Frame(double south, double west, double north, double east) {
            this.south = within(south, -MAX_LATITUDE, MAX_LATITUDE - SMALLEST);
            this.west = within(west, -180, 180 - SMALLEST);
            this.north = within(north, -MAX_LATITUDE + SMALLEST, MAX_LATITUDE);
            this.east = within(east, -180 + SMALLEST, 180);
        }

        /**
         * The frame a map shows, as the library says it: across the date line its longitudes go past 180 or
         * below -180, so they are kept as they are.
         */
        static Frame shown(double south, double west, double north, double east) {
            return new Frame(south, west, north, east, true);
        }

        private Frame(double south, double west, double north, double east, boolean asShown) {
            this.south = south;
            this.west = west;
            this.north = north;
            this.east = east;
        }

        /** With the margin around it. */
        Frame widened() {
            double latitudes = (north - south) * MARGIN;
            double longitudes = (east - west) * MARGIN;
            return shown(south - latitudes, west - longitudes, north + latitudes, east + longitudes);
        }

        /** Each edge within the projection, and the two apart: the library refuses bounds of no height. */
        private static double within(double value, double lowest, double highest) {
            return Math.max(lowest, Math.min(highest, value));
        }

        /** Longitudes count around the world, so that -175 is within 170 to 190. */
        boolean contains(double latitude, double longitude) {
            if (latitude < south || latitude > north) return false;
            double fromWest = ((longitude - west) % 360 + 360) % 360;
            return east - west >= 360 || fromWest <= east - west;
        }

        /** Latitude and longitude each; null without any, so the map keeps its own. */
        static Frame around(List<double[]> places) {
            double south = 90;
            double north = -90;
            double west = 180;
            double east = -180;
            for (double[] place : places) {
                if (!Double.isFinite(place[0]) || !Double.isFinite(place[1])) continue;
                south = Math.min(south, place[0]);
                north = Math.max(north, place[0]);
                west = Math.min(west, place[1]);
                east = Math.max(east, place[1]);
            }
            if (south > north) return null;
            double latitudes = Math.max(SMALLEST, (north - south) * (1 + 2 * MARGIN)) / 2;
            double longitudes = Math.max(SMALLEST, (east - west) * (1 + 2 * MARGIN)) / 2;
            double latitude = (south + north) / 2;
            double longitude = (west + east) / 2;
            return new Frame(latitude - latitudes, longitude - longitudes,
                latitude + latitudes, longitude + longitudes);
        }
    }

    private MapContent() {
    }

    static Module receiving(String frequency) {
        try {
            float value = Float.parseFloat(frequency);
            if (value >= ModuleBands.VHF_MIN && value <= ModuleBands.VHF_MAX) return Module.VHF;
            if (value >= ModuleBands.UHF_MIN && value <= ModuleBands.UHF_MAX) return Module.UHF;
        } catch (NumberFormatException | NullPointerException e) {
            return null;
        }
        return null;
    }

    private static boolean shows(MapOptions.Band band, Module module, Module radio) {
        switch (band) {
            case RADIO:
                return module != null && (radio == null || module == radio);
            case TWO_METRES:
                return module == Module.VHF;
            case SEVENTY_CENTIMETRES:
                return module == Module.UHF;
            default:
                return true;
        }
    }

    private static boolean isPlace(Double latitude, Double longitude) {
        return latitude != null && longitude != null && !latitude.isNaN() && !longitude.isNaN()
            && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }

    /**
     * The memories with a position on the layers and the band that are on, from all groups; the nearest first
     * once our position is known, otherwise in the order of the list.
     *
     * @param receivable the lowest and highest frequency of the connected radio, or null without one
     */
    static List<Point> points(List<ChannelMemory> memories, MapOptions options, Module radio, double[] own,
                              float[] receivable) {
        List<Point> points = new ArrayList<>();
        for (ChannelMemory memory : memories) {
            Module module = receiving(memory.frequency);
            if (!options.layers.contains(MapOptions.layerOf(memory.kind)) || !shows(options.band, module, radio)
                    || !isPlace(memory.latitude, memory.longitude)) {
                continue;
            }
            boolean tunable = receivable != null
                && MemoryRules.isReceivable(memory, receivable[0], receivable[1]);
            points.add(new Point(memory, module, tunable, own));
        }
        // Stable: the order of the list among places as far away.
        if (own != null) points.sort(Comparator.comparingDouble(point -> point.distance));
        return points;
    }

    private static String key(AprsEvent event) {
        String object = event.getObjectName();
        return event.getType() == AprsEvent.OBJECT_TYPE && object != null ? object.trim() : event.getFromCallsign();
    }

    private static boolean hasPosition(AprsEvent event) {
        int type = event.getType();
        return (type == AprsEvent.POSITION_TYPE || type == AprsEvent.OBJECT_TYPE || type == AprsEvent.WEATHER_TYPE)
            && (event.getPositionLat() != 0 || event.getPositionLong() != 0)
            && isPlace(event.getPositionLat(), event.getPositionLong());
    }

    private static boolean isOwn(AprsEvent event, String callsign) {
        return AprsCallsigns.clean(event.getFromCallsign()).equals(AprsCallsigns.clean(callsign));
    }

    /**
     * The stations heard within the window, each at its last position; the nearest first once our position is
     * known, our own station last, as it has no distance. Otherwise the one heard last first.
     */
    static List<Station> stations(List<AprsPositions.Heard> heard, MapOptions options, boolean aprsEnabled,
                                  String callsign, double[] own, long nowMs) {
        List<Station> stations = new ArrayList<>();
        if (!aprsEnabled || !options.layers.contains(MapOptions.Layer.STATIONS)) return stations;
        long since = options.window.since(nowMs);
        Map<String, AprsPositions.Heard> newest = new LinkedHashMap<>();
        for (AprsPositions.Heard one : heard) {
            if (one.event.getLastSeenMs() < since || !hasPosition(one.event) || key(one.event) == null) continue;
            newest.merge(key(one.event), one,
                (old, next) -> next.event.getLastSeenMs() >= old.event.getLastSeenMs() ? next : old);
        }
        for (Map.Entry<String, AprsPositions.Heard> entry : newest.entrySet()) {
            if (entry.getValue().removed) continue;
            boolean ownStation = isOwn(entry.getValue().event, callsign);
            stations.add(new Station(entry.getKey(), entry.getValue(), ownStation ? null : own));
        }
        Comparator<Station> order = own == null
            ? Comparator.<Station>comparingLong(station -> station.event.getLastSeenMs()).reversed()
            : Comparator.comparingDouble(station -> station.distance == null ? Double.MAX_VALUE : station.distance);
        stations.sort(order.thenComparing(station -> station.id));
        return stations;
    }

    /** A station can chat, but not an object, and not our own station. */
    static boolean offersChat(Station station, String callsign) {
        return station.event.getType() != AprsEvent.OBJECT_TYPE && !isOwn(station.event, callsign);
    }

    /** What of the map, in dp from each side, the floating controls and the markers' names need. */
    static final class Insets {
        /** Half of the widest name. */
        private static final int SIDE = 72;
        /** The switch between map and list, and half a marker. */
        private static final int TOP = 72;
        /** The buttons one above the other, or in a row on a low screen, and the name below a marker. */
        private static final int BOTTOM = 222;
        private static final int BOTTOM_LOW = 110;
        /** Of each direction of the map, at most this goes to the insets. */
        private static final double MOST = 0.6;

        final int left;
        final int top;
        final int right;
        final int bottom;

        private Insets(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        /** For a map of this size; smaller ones get less, in the same proportion. */
        static Insets of(boolean low, int width, int height) {
            int bottom = low ? BOTTOM_LOW : BOTTOM;
            double across = width > 0 ? Math.min(1, MOST * width / (2 * SIDE)) : 1;
            double down = height > 0 ? Math.min(1, MOST * height / (TOP + bottom)) : 1;
            return new Insets((int) (SIDE * across), (int) (TOP * down), (int) (SIDE * across),
                (int) (bottom * down));
        }
    }
}
