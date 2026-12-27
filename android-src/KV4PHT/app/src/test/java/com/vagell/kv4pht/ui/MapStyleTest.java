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

import java.io.IOException;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What the map asks of the network: nothing without consent, and with it as the tile policy says. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class MapStyleTest {
    @Test public void withoutTilesTheStyleNamesNoServerAtAll() throws JSONException {
        String style = MapStyle.json(false);
        assertFalse(style.contains("http"));
        JSONObject json = new JSONObject(style);
        assertEquals(0, json.getJSONObject("sources").length());
        assertEquals("background", json.getJSONArray("layers").getJSONObject(0).getString("type"));
    }

    @Test public void withTilesTheyComeFromTheOneAddressThePolicyAllows() throws JSONException {
        JSONObject source = new JSONObject(MapStyle.json(true)).getJSONObject("sources").getJSONObject("osm");
        assertEquals("https://tile.openstreetmap.org/{z}/{x}/{y}.png", source.getJSONArray("tiles").getString(0));
        assertEquals(256, source.getInt("tileSize"));
        assertEquals(19, source.getInt("maxzoom"));
    }

    @Test public void everyRequestNamesTheAppAndNothingElse() throws IOException {
        String[] sent = new String[1];
        OkHttpClient client = MapStyle.tileClient("2.1").newBuilder().addInterceptor(chain -> {
            sent[0] = chain.request().header("User-Agent");
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_2).code(200)
                .message("OK").body(ResponseBody.create(null, new byte[0])).build();
        }).build();
        client.newCall(new Request.Builder().url("https://tile.example.com/0/0/0.png")
            .header("User-Agent", "MapLibre Android/1 (Pixel)").build()).execute().close();
        assertEquals("kv4pHT/2.1 (Android; com.vagell.kv4pht)", sent[0]);
        assertTrue(client.interceptors().size() >= 1);
    }
}
