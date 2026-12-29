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

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import java.util.List;

/**
 * What the map page needs from a map library. The library draws natively and needs a device, so the page is
 * tested with a stand-in.
 */
interface MapEngine {
    interface Listener {
        void onTap(String markerId);
        /** The user moved or zoomed the map; it is not framed anew from then on. */
        void onMovedByHand();
        void onCameraIdle(double zoom);
    }

    interface Factory {
        MapEngine create(Context context, Listener listener);
    }

    /** An icon centred on a place. */
    final class Marker {
        final String id;
        final double latitude;
        final double longitude;
        final Bitmap icon;

        Marker(String id, double latitude, double longitude, Bitmap icon) {
            this.id = id;
            this.latitude = latitude;
            this.longitude = longitude;
            this.icon = icon;
        }
    }

    View view();
    /** Without tiles the markers are on a plain background, and nothing is asked of the network. */
    void setTiles(boolean shown);
    void setMarkers(List<Marker> markers);
    void frame(MapContent.Frame frame, MapContent.Insets insets);

    /** What can be seen, or null while that is not known. */
    MapContent.Frame visible();
    void centre(double latitude, double longitude);
    double zoom();
    void onStart();
    void onResume();
    void onPause();
    void onStop();
    void onDestroy();
    void onLowMemory();
}
