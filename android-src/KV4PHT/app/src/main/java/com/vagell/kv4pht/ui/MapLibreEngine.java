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
import android.graphics.PointF;
import android.view.View;
import androidx.annotation.NonNull;
import com.vagell.kv4pht.BuildConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdate;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.module.http.HttpRequestUtil;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.Point;

/** The map drawn by MapLibre Native (ADR-0087). Nothing here runs without a device. */
final class MapLibreEngine implements MapEngine {
    private static final String MARKERS = "kv4p-markers";
    private static final String ID = "id";
    private static final String ICON = "icon";
    /** Zoom when the map is centred on a single place. */
    private static final double CLOSE = 13;

    private final MapView view;
    private final Listener listener;
    /** The images of the style, by marker. */
    private final Map<String, Bitmap> images = new HashMap<>();
    private MapLibreMap map;
    private Style style;
    private boolean tiles;
    private List<Marker> markers = new ArrayList<>();
    private CameraUpdate pendingCamera;
    /** Each style loads for itself; only the newest one counts. */
    private int styleRequest;

    MapLibreEngine(Context context, Listener listener) {
        this.listener = listener;
        // Before the first request: the library names itself otherwise.
        HttpRequestUtil.setOkHttpClient(MapStyle.tileClient(BuildConfig.VERSION_NAME));
        MapLibre.getInstance(context.getApplicationContext());
        view = new MapView(context);
        // TalkBack reads the list instead, which holds the same.
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        view.onCreate(null);
        view.getMapAsync(this::onMap);
    }

    private void onMap(MapLibreMap ready) {
        map = ready;
        // Only what is looked at is asked for: the tile usage policy allows no fetching ahead.
        map.setPrefetchZoomDelta(0);
        map.setMaxZoomPreference(MapStyle.MAX_ZOOM);
        // The library's own marks; the page names the source of the tiles itself.
        map.getUiSettings().setLogoEnabled(false);
        map.getUiSettings().setAttributionEnabled(false);
        map.getUiSettings().setRotateGesturesEnabled(false);
        map.getUiSettings().setTiltGesturesEnabled(false);
        map.addOnCameraMoveStartedListener(reason -> {
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) listener.onMovedByHand();
        });
        map.addOnCameraIdleListener(() -> listener.onCameraIdle(map.getCameraPosition().zoom));
        map.addOnMapClickListener(this::onClick);
        loadStyle();
        if (pendingCamera != null) map.moveCamera(pendingCamera);
        pendingCamera = null;
    }

    private boolean onClick(@NonNull LatLng place) {
        PointF point = map.getProjection().toScreenLocation(place);
        List<Feature> found = map.queryRenderedFeatures(point, MARKERS);
        if (found.isEmpty()) return false;
        listener.onTap(found.get(0).getStringProperty(ID));
        return true;
    }

    private void loadStyle() {
        if (map == null) return;
        style = null;
        int request = ++styleRequest;
        map.setStyle(new Style.Builder().fromJson(MapStyle.json(tiles)), loaded -> {
            if (request != styleRequest) return;
            style = loaded;
            images.clear();
            style.addSource(new GeoJsonSource(MARKERS));
            style.addLayer(new SymbolLayer(MARKERS, MARKERS).withProperties(
                PropertyFactory.iconImage(Expression.get(ICON)),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)));
            showMarkers();
        });
    }

    private void showMarkers() {
        if (style == null) return;
        List<Feature> features = new ArrayList<>();
        Set<String> shown = new HashSet<>();
        for (Marker marker : markers) {
            // Uploading an image costs: only new and changed ones.
            if (images.get(marker.id) != marker.icon) style.addImage(marker.id, marker.icon);
            images.put(marker.id, marker.icon);
            shown.add(marker.id);
            Feature feature = Feature.fromGeometry(Point.fromLngLat(marker.longitude, marker.latitude));
            feature.addStringProperty(ID, marker.id);
            feature.addStringProperty(ICON, marker.id);
            features.add(feature);
        }
        for (Iterator<String> gone = images.keySet().iterator(); gone.hasNext();) {
            String id = gone.next();
            if (shown.contains(id)) continue;
            style.removeImage(id);
            gone.remove();
        }
        GeoJsonSource source = style.getSourceAs(MARKERS);
        if (source != null) source.setGeoJson(FeatureCollection.fromFeatures(features));
    }

    private void move(CameraUpdate update) {
        if (map == null) pendingCamera = update;
        else map.moveCamera(update);
    }

    @Override public View view() {
        return view;
    }

    @Override public void setTiles(boolean shown) {
        if (tiles == shown) return;
        tiles = shown;
        loadStyle();
    }

    @Override public void setMarkers(List<Marker> shown) {
        markers = new ArrayList<>(shown);
        showMarkers();
    }

    @Override public void frame(MapContent.Frame frame, MapContent.Insets insets) {
        float density = view.getResources().getDisplayMetrics().density;
        move(CameraUpdateFactory.newLatLngBounds(
            LatLngBounds.from(frame.north, frame.east, frame.south, frame.west),
            Math.round(insets.left * density), Math.round(insets.top * density),
            Math.round(insets.right * density), Math.round(insets.bottom * density)));
    }

    @Override public MapContent.Frame visible() {
        if (map == null || view.getWidth() == 0) return null;
        LatLngBounds bounds = map.getProjection().getVisibleRegion().latLngBounds;
        return MapContent.Frame.shown(bounds.latitudeSouth, bounds.longitudeWest,
            bounds.latitudeNorth, bounds.longitudeEast);
    }

    @Override public void centre(double latitude, double longitude) {
        move(CameraUpdateFactory.newLatLngZoom(new LatLng(latitude, longitude),
            map == null ? CLOSE : Math.max(CLOSE, map.getCameraPosition().zoom)));
    }

    @Override public double zoom() {
        return map == null ? 0 : map.getCameraPosition().zoom;
    }

    @Override public void onStart() {
        view.onStart();
    }

    @Override public void onResume() {
        view.onResume();
    }

    @Override public void onPause() {
        view.onPause();
    }

    @Override public void onStop() {
        view.onStop();
    }

    @Override public void onDestroy() {
        view.onDestroy();
    }

    @Override public void onLowMemory() {
        view.onLowMemory();
    }
}
