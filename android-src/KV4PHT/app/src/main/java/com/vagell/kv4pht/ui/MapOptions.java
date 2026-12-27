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

import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.ChannelMemory;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** What the map shows and how, as the settings store it. All of it stays on this device. */
final class MapOptions {
    /** One for each kind of memory and one for the APRS stations. */
    enum Layer { REPEATERS, FREQUENCIES, BEACONS, STATIONS }

    enum Band {
        /** The band of the connected radio; before a radio is known, 2 m and 70 cm. */
        RADIO,
        TWO_METRES,
        SEVENTY_CENTIMETRES,
        /** Also the memories that neither module receives. */
        ALL
    }

    /** How far back the map shows the APRS stations heard. */
    enum Window {
        QUARTER_HOUR(15), HOUR(60), SIX_HOURS(6 * 60), DAY(24 * 60), ALL(0);

        /** 0 for all that was heard. */
        final long milliseconds;

        Window(int minutes) {
            milliseconds = minutes * 60_000L;
        }

        long since(long nowMs) {
            return milliseconds == 0 ? Long.MIN_VALUE : nowMs - milliseconds;
        }
    }

    /** Whether map tiles may be loaded from the network. */
    enum Tiles { UNDECIDED, ON, OFF }

    final boolean enabled;
    final Set<Layer> layers;
    final Band band;
    final Window window;
    final boolean asList;
    final Tiles tiles;

    private MapOptions(boolean enabled, Set<Layer> layers, Band band, Window window, boolean asList, Tiles tiles) {
        this.enabled = enabled;
        this.layers = Collections.unmodifiableSet(layers);
        this.band = band;
        this.window = window;
        this.asList = asList;
        this.tiles = tiles;
    }

    static MapOptions of(Map<String, String> settings) {
        String tiles = settings.get(AppSetting.SETTING_MAP_TILES);
        return new MapOptions(
            !"false".equals(settings.get(AppSetting.SETTING_MAP_ENABLED)),
            layers(settings.get(AppSetting.SETTING_MAP_LAYERS)),
            value(Band.class, settings.get(AppSetting.SETTING_MAP_BAND), Band.RADIO),
            value(Window.class, settings.get(AppSetting.SETTING_MAP_WINDOW), Window.HOUR),
            Boolean.parseBoolean(settings.get(AppSetting.SETTING_MAP_AS_LIST)),
            tiles == null ? Tiles.UNDECIDED : Boolean.parseBoolean(tiles) ? Tiles.ON : Tiles.OFF);
    }

    private static <E extends Enum<E>> E value(Class<E> type, String stored, E fallback) {
        for (E value : type.getEnumConstants()) {
            if (value.name().equals(stored)) return value;
        }
        return fallback;
    }

    private static Set<Layer> layers(String stored) {
        if (stored == null) return EnumSet.of(Layer.REPEATERS, Layer.BEACONS, Layer.STATIONS);
        Set<Layer> layers = EnumSet.noneOf(Layer.class);
        for (String name : stored.split(",")) {
            Layer layer = value(Layer.class, name, null);
            if (layer != null) layers.add(layer);
        }
        return layers;
    }

    static String encode(Set<Layer> layers) {
        StringBuilder stored = new StringBuilder();
        for (Layer layer : layers) {
            stored.append(stored.length() == 0 ? "" : ",").append(layer.name());
        }
        return stored.toString();
    }

    static Layer layerOf(String kind) {
        if (ChannelMemory.KIND_REPEATER.equals(kind)) return Layer.REPEATERS;
        return ChannelMemory.KIND_BEACON.equals(kind) ? Layer.BEACONS : Layer.FREQUENCIES;
    }

    MapOptions withLayers(Set<Layer> value) {
        return new MapOptions(enabled, value, band, window, asList, tiles);
    }

    MapOptions withBand(Band value) {
        return new MapOptions(enabled, layers, value, window, asList, tiles);
    }

    MapOptions withWindow(Window value) {
        return new MapOptions(enabled, layers, band, value, asList, tiles);
    }

    MapOptions withList(boolean value) {
        return new MapOptions(enabled, layers, band, window, value, tiles);
    }

    MapOptions withTiles(Tiles value) {
        return new MapOptions(enabled, layers, band, window, asList, value);
    }
}
