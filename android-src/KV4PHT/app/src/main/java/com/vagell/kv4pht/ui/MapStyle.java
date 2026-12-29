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

import okhttp3.OkHttpClient;

/**
 * What the map asks of the network (ADR-0087). Without consent its style names no server; with it, tiles come
 * from the one address the tile usage policy of OpenStreetMap allows, under the app's own name.
 */
final class MapStyle {
    static final String TILES = "https://tile.openstreetmap.org/{z}/{x}/{y}.png";
    static final int MAX_ZOOM = 19;
    /** Behind the markers where there is no map. */
    private static final String BACKGROUND = "#DDE1DD";

    private MapStyle() {
    }

    static String json(boolean tiles) {
        String source = tiles ? "\"osm\":{\"type\":\"raster\",\"tiles\":[\"" + TILES + "\"],\"tileSize\":256,"
            + "\"maxzoom\":" + MAX_ZOOM + "}" : "";
        String layer = tiles ? ",{\"id\":\"osm\",\"type\":\"raster\",\"source\":\"osm\"}" : "";
        return "{\"version\":8,\"sources\":{" + source + "},\"layers\":[{\"id\":\"background\",\"type\":"
            + "\"background\",\"paint\":{\"background-color\":\"" + BACKGROUND + "\"}}" + layer + "]}";
    }

    /** The app and its version; nothing about the user or the device. */
    static String userAgent(String version) {
        return "kv4pHT/" + version + " (Android; com.vagell.kv4pht)";
    }

    /** Names the app in every request, in place of the library's default. */
    static OkHttpClient tileClient(String version) {
        String agent = userAgent(version);
        return new OkHttpClient.Builder()
            .addInterceptor(chain -> chain.proceed(
                chain.request().newBuilder().header("User-Agent", agent).build()))
            .build();
    }
}
