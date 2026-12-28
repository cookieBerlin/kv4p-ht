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
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Markers that would cover each other become one, until the map is zoomed in far enough. */
public class MapClustersTest {
    private static final MapClusters.Item A = new MapClusters.Item("a", 49.0, -72.0);
    private static final MapClusters.Item B = new MapClusters.Item("b", 49.001, -72.0);
    private static final MapClusters.Item C = new MapClusters.Item("c", 50.0, -72.0);

    @Test public void nearMarkersAreOneWhenZoomedOut() {
        List<MapClusters.Cluster> clusters = MapClusters.of(Arrays.asList(A, C, B), 8, 40);
        assertEquals(2, clusters.size());
        assertEquals(Arrays.asList(A, B), clusters.get(0).items);
        assertEquals(49.0005, clusters.get(0).latitude, 1e-9);
        assertEquals(Arrays.asList(C), clusters.get(1).items);
    }

    @Test public void theyComeApartWhenZoomedIn() {
        assertEquals(3, MapClusters.of(Arrays.asList(A, B, C), 17, 40).size());
    }

    @Test public void allOfTheWorldIsOneAndNothingIsNone() {
        assertEquals(1, MapClusters.of(Arrays.asList(A, B, C), 0, 40).size());
        assertTrue(MapClusters.of(new ArrayList<>(), 5, 40).isEmpty());
    }

    @Test public void neighboursAcrossAGridLineStillJoin() {
        // Every step of a tenth of a zoom level moves the lines of the grid.
        for (double zoom = 7; zoom < 9; zoom += 0.1) {
            assertEquals(1, MapClusters.of(Arrays.asList(A, B), zoom, 40).size());
        }
    }

    @Test public void onlyWhatZoomingCanSeparateSplits() {
        MapClusters.Cluster apart = MapClusters.of(Arrays.asList(A, B), 8, 40).get(0);
        assertTrue(apart.splits(19, 40));
        MapClusters.Cluster same = MapClusters.of(
            Arrays.asList(A, new MapClusters.Item("d", 49.0, -72.0)), 8, 40).get(0);
        assertFalse(same.splits(19, 40));
    }

    @Test public void manyMarkersAreSoonDone() {
        List<MapClusters.Item> items = new ArrayList<>();
        for (int i = 0; i < 20_000; i++) {
            items.add(new MapClusters.Item("i" + i, 45 + (i % 200) * 0.05, -75 + (i / 200) * 0.05));
        }
        int total = 0;
        for (MapClusters.Cluster cluster : MapClusters.of(items, 6, 40)) total += cluster.items.size();
        assertEquals(20_000, total);
    }
}
