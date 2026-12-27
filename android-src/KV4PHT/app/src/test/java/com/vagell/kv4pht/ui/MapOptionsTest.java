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

import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.ChannelMemory;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/** What the map shows and how, as the settings store it (ADR-0087). */
public class MapOptionsTest {
    private static MapOptions of(String... pairs) {
        Map<String, String> settings = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) settings.put(pairs[i], pairs[i + 1]);
        return MapOptions.of(settings);
    }

    @Test public void defaultsAreThoseOfTheAppleApp() {
        MapOptions options = of();
        assertTrue(options.enabled);
        assertEquals(EnumSet.of(MapOptions.Layer.REPEATERS, MapOptions.Layer.BEACONS, MapOptions.Layer.STATIONS),
            options.layers);
        assertEquals(MapOptions.Band.RADIO, options.band);
        assertEquals(MapOptions.Window.HOUR, options.window);
        assertFalse(options.asList);
        assertEquals(MapOptions.Tiles.UNDECIDED, options.tiles);
    }

    @Test public void storedChoicesAreRead() {
        MapOptions options = of(AppSetting.SETTING_MAP_ENABLED, "false",
            AppSetting.SETTING_MAP_LAYERS, "FREQUENCIES,STATIONS",
            AppSetting.SETTING_MAP_BAND, "SEVENTY_CENTIMETRES",
            AppSetting.SETTING_MAP_WINDOW, "DAY",
            AppSetting.SETTING_MAP_AS_LIST, "true",
            AppSetting.SETTING_MAP_TILES, "false");
        assertFalse(options.enabled);
        assertEquals(EnumSet.of(MapOptions.Layer.FREQUENCIES, MapOptions.Layer.STATIONS), options.layers);
        assertEquals(MapOptions.Band.SEVENTY_CENTIMETRES, options.band);
        assertEquals(MapOptions.Window.DAY, options.window);
        assertTrue(options.asList);
        assertEquals(MapOptions.Tiles.OFF, options.tiles);
        assertEquals(MapOptions.Tiles.ON, of(AppSetting.SETTING_MAP_TILES, "true").tiles);
    }

    @Test public void allLayersOffStaysOffAndUnknownValuesAreIgnored() {
        assertTrue(of(AppSetting.SETTING_MAP_LAYERS, "").layers.isEmpty());
        MapOptions options = of(AppSetting.SETTING_MAP_LAYERS, "BEACONS,PLANETS",
            AppSetting.SETTING_MAP_BAND, "6M", AppSetting.SETTING_MAP_WINDOW, "YEAR");
        assertEquals(EnumSet.of(MapOptions.Layer.BEACONS), options.layers);
        assertEquals(MapOptions.Band.RADIO, options.band);
        assertEquals(MapOptions.Window.HOUR, options.window);
    }

    @Test public void layersAreStoredAsRead() {
        String stored = MapOptions.encode(EnumSet.of(MapOptions.Layer.STATIONS, MapOptions.Layer.REPEATERS));
        assertEquals(EnumSet.of(MapOptions.Layer.STATIONS, MapOptions.Layer.REPEATERS),
            of(AppSetting.SETTING_MAP_LAYERS, stored).layers);
    }

    @Test public void eachKindHasItsLayer() {
        assertEquals(MapOptions.Layer.REPEATERS, MapOptions.layerOf(ChannelMemory.KIND_REPEATER));
        assertEquals(MapOptions.Layer.BEACONS, MapOptions.layerOf(ChannelMemory.KIND_BEACON));
        assertEquals(MapOptions.Layer.FREQUENCIES, MapOptions.layerOf(ChannelMemory.KIND_FREQUENCY));
        assertEquals(MapOptions.Layer.FREQUENCIES, MapOptions.layerOf("something new"));
    }

    @Test public void windowsHaveTheirLength() {
        assertEquals(15 * 60_000L, MapOptions.Window.QUARTER_HOUR.milliseconds);
        assertEquals(60 * 60_000L, MapOptions.Window.HOUR.milliseconds);
        assertEquals(6 * 60 * 60_000L, MapOptions.Window.SIX_HOURS.milliseconds);
        assertEquals(24 * 60 * 60_000L, MapOptions.Window.DAY.milliseconds);
        assertEquals(0, MapOptions.Window.ALL.milliseconds);
        assertEquals(Long.MIN_VALUE, MapOptions.Window.ALL.since(5_000_000));
        assertEquals(5_000_000 - 15 * 60_000L, MapOptions.Window.QUARTER_HOUR.since(5_000_000));
    }
}
