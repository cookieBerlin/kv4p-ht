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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Markers that would cover each other are drawn as one with their number. Measured as the map draws them:
 * Web Mercator, with a world 512 dp wide at zoom 0.
 */
final class MapClusters {
    private static final double WORLD = 512;

    static final class Item {
        final String id;
        final double latitude;
        final double longitude;

        Item(String id, double latitude, double longitude) {
            this.id = id;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    static final class Cluster {
        final List<Item> items = new ArrayList<>();
        /** The middle of its markers. */
        double latitude;
        double longitude;
        private final double x;
        private final double y;

        private Cluster(double x, double y) {
            this.x = x;
            this.y = y;
        }

        private void add(Item item) {
            items.add(item);
            latitude += (item.latitude - latitude) / items.size();
            longitude += (item.longitude - longitude) / items.size();
        }

        /** Whether zooming in as far as {@code maxZoom} shows more than one marker of it. */
        boolean splits(double maxZoom, double radius) {
            return of(items, maxZoom, radius).size() > 1;
        }
    }

    private MapClusters() {
    }

    private static double x(double longitude, double zoom) {
        return (longitude + 180) / 360 * WORLD * Math.pow(2, zoom);
    }

    private static double y(double latitude, double zoom) {
        double sine = Math.sin(Math.toRadians(Math.max(-85, Math.min(85, latitude))));
        return (0.5 - Math.log((1 + sine) / (1 - sine)) / (4 * Math.PI)) * WORLD * Math.pow(2, zoom);
    }

    private static long cell(long column, long row) {
        return column << 32 ^ (row & 0xffffffffL);
    }

    /** In the order of the items: each joins the first cluster within {@code radius} dp, or starts one. */
    static List<Cluster> of(List<Item> items, double zoom, double radius) {
        List<Cluster> clusters = new ArrayList<>();
        // A grid as wide as the radius, so that only the cells around an item are searched.
        Map<Long, List<Cluster>> grid = new HashMap<>();
        for (Item item : items) {
            double x = x(item.longitude, zoom);
            double y = y(item.latitude, zoom);
            long column = (long) Math.floor(x / radius);
            long row = (long) Math.floor(y / radius);
            Cluster near = null;
            for (long i = column - 1; i <= column + 1 && near == null; i++) {
                for (long j = row - 1; j <= row + 1 && near == null; j++) {
                    for (Cluster cluster : grid.getOrDefault(cell(i, j), List.of())) {
                        if (Math.hypot(cluster.x - x, cluster.y - y) <= radius) {
                            near = cluster;
                            break;
                        }
                    }
                }
            }
            if (near == null) {
                near = new Cluster(x, y);
                clusters.add(near);
                grid.computeIfAbsent(cell(column, row), key -> new ArrayList<>()).add(near);
            }
            near.add(item);
        }
        return clusters;
    }
}
