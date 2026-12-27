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

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.util.Log;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.AprsPositions;
import com.vagell.kv4pht.data.ChannelMemory;
import io.github.dkaukov.aprs.AprsEvent;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;

/**
 * The page with the memories and APRS stations on a map, or as a list by distance (ADR-0087). What is on it is
 * decided by {@link MapContent}; this draws it. Nothing of it is logged.
 */
final class MapPage {
    /** How often the ages of the stations and our position are looked at while the page is shown. */
    private static final long REFRESH_MS = 60_000L;
    private static final double CLUSTER_DP = 40;
    /** As MainLayout: below this height things stand side by side. */
    private static final int LOW_DP = 500;
    private static final int CARD_DP = 260;
    /** Packets come in bursts: they are read once for all that arrive in this time. */
    private static final long COALESCE_MS = 500;
    /** Enough for every marker that fits on a screen. */
    private static final int ICONS = 256;
    private static final String TAG = "MapPage";
    private static final String OWN = "own";
    private static final String MEMORY = "memory:";
    private static final String STATION = "station:";
    private static final String CLUSTER = "cluster:";
    private static final String REPORT_ISSUE = "https://www.openstreetmap.org/fixthemap";
    private static final String COPYRIGHT = "https://www.openstreetmap.org/copyright";

    /** What the page needs from the main screen. */
    interface Host {
        String callsign();
        boolean aprsEnabled();
        /** The module of the radio, or null before it is known. */
        MapContent.Module radioModule();
        /** The lowest and highest frequency of the connected radio, or null without one. */
        float[] receivableRange();
        /** All memories, of all groups. */
        List<ChannelMemory> memories();
        void tune(ChannelMemory memory);
        void showPackets(String callsign);
        void openChat(String callsign);
        void requestLocation(Runnable granted);
    }

    private final Activity activity;
    private final Host host;
    private final AppDatabase database;
    private final MapEngine.Factory factory;
    private final Executor executor;
    private final ExecutorService ownExecutor;
    private final LongSupplier clock;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Rows rows = new Rows();

    private final LruCache<String, Bitmap> icons = new LruCache<>(ICONS);
    private String drawn = "";
    private boolean packetsWaiting;

    private MapOptions options = MapOptions.of(Collections.emptyMap());
    private AprsUnits units = AprsUnits.SYSTEM;
    private MapEngine engine;
    private boolean engineFailed;
    private boolean shown;
    private boolean paused;
    private boolean settingsKnown;
    private boolean movedByHand;
    private boolean askedForTiles;
    private boolean positionRefused;
    private boolean centreWanted;
    private double[] position;
    private long positionAskedMs;
    private List<AprsPositions.Heard> heard = Collections.emptyList();
    private List<MapContent.Point> points = Collections.emptyList();
    private List<MapContent.Station> stations = Collections.emptyList();
    private final Map<String, MapClusters.Cluster> clusters = new LinkedHashMap<>();
    private String framed;
    private String selected;
    private double zoom;
    /** The margin above the navigation bar that the other pages have, while this page takes it away. */
    private int navigationMargin = -1;
    private androidx.appcompat.app.AlertDialog consent;

    MapPage(Activity activity, Host host, AppDatabase database, MapEngine.Factory factory) {
        this(activity, host, database, factory, null, System::currentTimeMillis);
    }

    MapPage(Activity activity, Host host, AppDatabase database, MapEngine.Factory factory, Executor executor,
            LongSupplier clock) {
        this.activity = activity;
        this.host = host;
        this.database = database;
        this.factory = factory;
        this.clock = clock;
        ownExecutor = executor == null ? Executors.newSingleThreadExecutor() : null;
        this.executor = executor == null ? ownExecutor : executor;
        RecyclerView list = activity.findViewById(R.id.mapList);
        list.setLayoutManager(new LinearLayoutManager(activity));
        list.setAdapter(rows);
        arrange(activity.getResources().getConfiguration());
        click(R.id.mapModeMap, () -> setList(false));
        click(R.id.mapModeList, () -> setList(true));
        click(R.id.mapShowAll, this::showAll);
        click(R.id.mapMyPosition, this::showMyPosition);
        click(R.id.mapLayers, this::showLayers);
        click(R.id.mapLoadTiles, this::askForTiles);
        click(R.id.mapCardClose, () -> select(null));
        click(R.id.mapAttribution, () -> open(COPYRIGHT));
        activity.findViewById(R.id.mapHolder).setContentDescription(activity.getString(R.string.map_screen_reader));
        if (activity instanceof LifecycleOwner) {
            ((LifecycleOwner) activity).getLifecycle().addObserver((LifecycleEventObserver) (owner, event) ->
                follow(event));
        }
    }

    Host host() {
        return host;
    }

    private void click(int id, Runnable action) {
        activity.findViewById(id).setOnClickListener(view -> action.run());
    }

    private boolean isVisible() {
        return shown && !paused;
    }

    private void follow(Lifecycle.Event event) {
        if (event == Lifecycle.Event.ON_PAUSE) {
            paused = true;
            main.removeCallbacks(tick);
        } else if (event == Lifecycle.Event.ON_RESUME) {
            paused = false;
            if (shown) main.post(this::enter);
        }
        if (engine == null) return;
        switch (event) {
            case ON_START:
                engine.onStart();
                break;
            case ON_RESUME:
                engine.onResume();
                break;
            case ON_PAUSE:
                engine.onPause();
                break;
            case ON_STOP:
                engine.onStop();
                break;
            case ON_DESTROY:
                close();
                break;
            default:
                break;
        }
    }

    void onLowMemory() {
        if (engine != null) engine.onLowMemory();
    }

    void close() {
        main.removeCallbacks(tick);
        if (consent != null) consent.dismiss();
        releaseEngine();
        engineFailed = true;
        main.removeCallbacks(readPackets);
        if (ownExecutor != null) ownExecutor.shutdown();
    }

    /** Frees the map library's surface and memory; the page makes it anew when it is shown. */
    private void releaseEngine() {
        if (engine == null) return;
        ((FrameLayout) activity.findViewById(R.id.mapHolder)).removeView(engine.view());
        engine.onPause();
        engine.onStop();
        engine.onDestroy();
        engine = null;
        drawn = "";
    }

    void applySettings(Map<String, String> settings) {
        options = MapOptions.of(settings);
        units = AprsUnits.of(settings.get(AppSetting.SETTING_APRS_UNITS));
        settingsKnown = true;
        if (!options.enabled) releaseEngine();
        render();
        if (isVisible()) reload();
    }

    boolean isEnabled() {
        return options.enabled;
    }

    /** Whether this is the page the user chose. */
    void setShown(boolean value) {
        if (shown == value) return;
        shown = value;
        activity.findViewById(R.id.mapPage).setVisibility(value ? View.VISIBLE : View.GONE);
        takeNavigationMargin(value);
        if (value) {
            enter();
        } else {
            askedForTiles = false;
            main.removeCallbacks(tick);
        }
    }

    /** MainLayout leaves room above the navigation bar for the PTT button, which this page does not have. */
    private void takeNavigationMargin(boolean take) {
        View navigation = activity.findViewById(R.id.bottomNavigationView);
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) navigation.getLayoutParams();
        if (take) {
            navigationMargin = params.topMargin;
            params.topMargin = 0;
        } else if (navigationMargin >= 0) {
            params.topMargin = navigationMargin;
            navigationMargin = -1;
        }
        navigation.setLayoutParams(params);
    }

    /** After MainLayout has set the margins anew. */
    void onConfigurationChanged(Configuration configuration) {
        arrange(configuration);
        if (shown) takeNavigationMargin(true);
    }

    /** On a low screen the card stands beside the map, and the buttons over it in a row. */
    private void arrange(Configuration configuration) {
        boolean low = configuration.screenHeightDp < LOW_DP;
        float density = activity.getResources().getDisplayMetrics().density;
        activity.<LinearLayout>findViewById(R.id.mapPage)
            .setOrientation(low ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        View frame = activity.findViewById(R.id.mapFrame);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) frame.getLayoutParams();
        params.width = low ? 0 : ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = low ? ViewGroup.LayoutParams.MATCH_PARENT : 0;
        frame.setLayoutParams(params);
        View card = activity.findViewById(R.id.mapCard);
        params = (LinearLayout.LayoutParams) card.getLayoutParams();
        params.width = low ? Math.round(CARD_DP * density) : ViewGroup.LayoutParams.MATCH_PARENT;
        card.setLayoutParams(params);
        activity.<LinearLayout>findViewById(R.id.mapButtons)
            .setOrientation(low ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    }

    private void enter() {
        if (!isVisible()) return;
        render();
        reload();
        main.removeCallbacks(tick);
        main.postDelayed(tick, REFRESH_MS);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!isVisible()) return;
            reload();
            main.postDelayed(this, REFRESH_MS);
        }
    };

    /** The memories or the radio changed. */
    void refresh() {
        if (shown) render();
    }

    private final Runnable readPackets = () -> {
        packetsWaiting = false;
        reload();
    };

    /** Packets arrived; those that follow at once are read with them. */
    void onPackets() {
        if (!isVisible() || packetsWaiting) return;
        packetsWaiting = true;
        main.postDelayed(readPackets, COALESCE_MS);
    }

    /** Reads the stored packets, only while the stations can be seen. */
    void reload() {
        if (!isVisible()) return;
        refreshPosition();
        if (!host.aprsEnabled() || !options.layers.contains(MapOptions.Layer.STATIONS)) {
            render();
            return;
        }
        long since = options.window.since(clock.getAsLong());
        executor.execute(() -> {
            List<AprsPositions.Heard> read = AprsPositions.read(database, since, AprsPositions.LIMIT);
            if (ownExecutor == null) show(read);
            else activity.runOnUiThread(() -> show(read));
        });
    }

    void show(List<AprsPositions.Heard> read) {
        heard = read;
        render();
    }

    // Position

    private boolean mayLocate() {
        return activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
            || activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    /** Read only while the page is shown and access is granted, and it stays on the device. */
    @SuppressLint("MissingPermission")
    private void refreshPosition() {
        if (!mayLocate()) {
            position = null;
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (!isVisible() || (positionAskedMs != 0 && now - positionAskedMs < REFRESH_MS)) return;
        positionAskedMs = now;
        try {
            LocationServices.getFusedLocationProviderClient(activity)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                .addOnSuccessListener(activity, location -> {
                    if (location != null) setPosition(location.getLatitude(), location.getLongitude());
                });
        } catch (SecurityException e) {
            Log.w(TAG, "No access to the location");
        }
    }

    void setPosition(double latitude, double longitude) {
        position = new double[] {latitude, longitude};
        render();
        if (centreWanted && engine != null) engine.centre(latitude, longitude);
        centreWanted = false;
    }

    /** Asks for access where it is missing: the page never asks by itself. */
    private void showMyPosition() {
        if (!mayLocate()) {
            positionRefused = true;
            host.requestLocation(() -> {
                centreWanted = true;
                positionAskedMs = 0;
                refreshPosition();
                render();
            });
        } else if (position != null && engine != null) {
            movedByHand = true;
            engine.centre(position[0], position[1]);
        } else {
            centreWanted = true;
            positionAskedMs = 0;
            refreshPosition();
        }
    }

    // Choices

    private void save(String key, String value) {
        executor.execute(() -> database.saveAppSetting(key, value));
    }

    private void setList(boolean list) {
        if (options.asList == list) return;
        options = options.withList(list);
        save(AppSetting.SETTING_MAP_AS_LIST, Boolean.toString(list));
        selected = null;
        render();
    }

    private void setTiles(boolean load) {
        options = options.withTiles(load ? MapOptions.Tiles.ON : MapOptions.Tiles.OFF);
        save(AppSetting.SETTING_MAP_TILES, Boolean.toString(load));
        render();
    }

    /** Before the first tile is loaded: what the provider learns, and yes or no. */
    private void askForTiles() {
        if (consent != null && consent.isShowing()) return;
        consent = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_KV4PHT_MapDialog)
            .setTitle(R.string.map_consent_title)
            .setMessage(R.string.map_consent_message)
            .setPositiveButton(R.string.map_consent_load, (dialog, which) -> setTiles(true))
            .setNegativeButton(R.string.map_consent_not_now, (dialog, which) -> setTiles(false))
            .show();
    }

    private void setLayers(Set<MapOptions.Layer> layers) {
        options = options.withLayers(layers);
        save(AppSetting.SETTING_MAP_LAYERS, MapOptions.encode(layers));
        render();
        reload();
    }

    BottomSheetDialog showLayers() {
        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        sheet.setContentView(R.layout.map_layers_sheet);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        layerBox(sheet, R.id.mapLayerRepeaters, MapOptions.Layer.REPEATERS);
        layerBox(sheet, R.id.mapLayerFrequencies, MapOptions.Layer.FREQUENCIES);
        layerBox(sheet, R.id.mapLayerBeacons, MapOptions.Layer.BEACONS);
        layerBox(sheet, R.id.mapLayerStations, MapOptions.Layer.STATIONS);

        int[] bands = {R.id.mapBandRadio, R.id.mapBandTwo, R.id.mapBandSeventy, R.id.mapBandAll};
        RadioGroup band = sheet.findViewById(R.id.mapBandGroup);
        band.check(bands[options.band.ordinal()]);
        band.setOnCheckedChangeListener((group, id) -> {
            for (int i = 0; i < bands.length; i++) {
                if (bands[i] != id) continue;
                options = options.withBand(MapOptions.Band.values()[i]);
                save(AppSetting.SETTING_MAP_BAND, options.band.name());
                render();
            }
        });
        int[] windows = {R.id.mapWindowQuarter, R.id.mapWindowHour, R.id.mapWindowSix, R.id.mapWindowDay,
            R.id.mapWindowAll};
        RadioGroup window = sheet.findViewById(R.id.mapWindowGroup);
        window.check(windows[options.window.ordinal()]);
        window.setOnCheckedChangeListener((group, id) -> {
            for (int i = 0; i < windows.length; i++) {
                if (windows[i] != id) continue;
                options = options.withWindow(MapOptions.Window.values()[i]);
                save(AppSetting.SETTING_MAP_WINDOW, options.window.name());
                render();
                reload();
            }
        });
        sheet.findViewById(R.id.mapStationSection).setVisibility(host.aprsEnabled() ? View.VISIBLE : View.GONE);
        Switch tiles = sheet.findViewById(R.id.mapTilesSwitch);
        tiles.setChecked(options.tiles == MapOptions.Tiles.ON);
        // Switching it on asks first, so that what the provider learns is always said.
        tiles.setOnCheckedChangeListener((button, checked) -> {
            if (checked && options.tiles != MapOptions.Tiles.ON) {
                sheet.dismiss();
                askForTiles();
            } else if (!checked) {
                setTiles(false);
            }
        });
        sheet.findViewById(R.id.mapReportIssue).setOnClickListener(view -> open(REPORT_ISSUE));
        sheet.findViewById(R.id.mapAbout).setOnClickListener(view -> showAbout());
        sheet.show();
        return sheet;
    }

    private void layerBox(BottomSheetDialog sheet, int id, MapOptions.Layer layer) {
        CheckBox box = sheet.findViewById(id);
        box.setChecked(options.layers.contains(layer));
        box.setOnCheckedChangeListener((CompoundButton button, boolean checked) -> {
            Set<MapOptions.Layer> layers = EnumSet.noneOf(MapOptions.Layer.class);
            layers.addAll(options.layers);
            if (checked) layers.add(layer);
            else layers.remove(layer);
            setLayers(layers);
        });
    }

    private void showAbout() {
        String licence = "";
        try (InputStream in = activity.getResources().openRawResource(R.raw.maplibre_license)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) bytes.write(buffer, 0, n);
            licence = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.w(TAG, "No licence text");
        }
        new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_KV4PHT_MapDialog)
            .setTitle(R.string.map_about)
            .setMessage(activity.getString(R.string.map_about_text, licence))
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }

    private void open(String address) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)));
        } catch (RuntimeException e) {
            Log.w(TAG, "Nothing opens a web page here");
        }
    }

    // Drawing

    private void render() {
        // Also while hidden or on the list: consent withdrawn must stop the tiles at once.
        if (engine != null && settingsKnown) engine.setTiles(options.tiles == MapOptions.Tiles.ON);
        if (!shown) return;
        points = MapContent.points(host.memories(), options, host.radioModule(), position, host.receivableRange());
        stations = MapContent.stations(heard, options, host.aprsEnabled(), host.callsign(), position,
            clock.getAsLong());
        boolean asList = options.asList || engineFailed;
        if (!asList && settingsKnown && options.enabled && isVisible()) createEngine();
        asList = options.asList || engineFailed;

        MaterialButtonToggleGroup toggle = activity.findViewById(R.id.mapModeToggle);
        toggle.check(asList ? R.id.mapModeList : R.id.mapModeMap);
        visible(R.id.mapModeToggle, !engineFailed);
        visible(R.id.mapList, asList);
        visible(R.id.mapHolder, !asList);
        visible(R.id.mapShowAll, !asList);
        visible(R.id.mapMyPosition, mayLocate()
            ? !asList : !positionRefused
                && !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION));
        activity.findViewById(R.id.mapShowAll).setEnabled(frame() != null);
        boolean tiles = options.tiles == MapOptions.Tiles.ON;
        visible(R.id.mapAttribution, !asList && tiles);
        visible(R.id.mapLoadTiles, !asList && !tiles);
        visible(R.id.mapEmpty, asList && points.isEmpty() && stations.isEmpty());
        TextView empty = activity.findViewById(R.id.mapEmpty);
        empty.setText(R.string.map_empty);

        rows.show(points, stations);
        if (!asList && engine != null && settingsKnown) {
            engine.setTiles(tiles);
            drawMarkers();
            frameAnew();
            if (options.tiles == MapOptions.Tiles.UNDECIDED && !askedForTiles && isVisible()) {
                askedForTiles = true;
                askForTiles();
            }
        }
        showCard(asList);
    }

    private void visible(int id, boolean visible) {
        activity.findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void createEngine() {
        if (engine != null || engineFailed) return;
        try {
            engine = factory.create(activity, new MapEngine.Listener() {
                @Override public void onTap(String markerId) {
                    tap(markerId);
                }

                @Override public void onMovedByHand() {
                    movedByHand = true;
                }

                @Override public void onCameraIdle(double value) {
                    zoom = value;
                    if (shown && engine != null) drawMarkers();
                }
            });
        } catch (RuntimeException | LinkageError e) {
            // A processor the library has no code for, or no graphics for it: the list shows the same.
            Log.w(TAG, "No map: " + e.getClass().getSimpleName());
            engineFailed = true;
            Snackbar.make(activity.findViewById(R.id.mainTopLevelLayout), R.string.map_unavailable,
                Snackbar.LENGTH_LONG).show();
            return;
        }
        ((FrameLayout) activity.findViewById(R.id.mapHolder)).addView(engine.view(),
            new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        zoom = engine.zoom();
        framed = null;
        drawn = "";
        if (activity instanceof LifecycleOwner) {
            Lifecycle.State state = ((LifecycleOwner) activity).getLifecycle().getCurrentState();
            if (state.isAtLeast(Lifecycle.State.STARTED)) engine.onStart();
            if (state.isAtLeast(Lifecycle.State.RESUMED)) engine.onResume();
        }
    }

    private Bitmap icon(MapContent.Point point) {
        String mark = mark(point.module);
        String key = "memory " + point.memory.kind + ' ' + mark + ' ' + point.memory.name;
        Bitmap icon = icons.get(key);
        if (icon == null) {
            icons.put(key, icon = MarkerBitmaps.memory(activity, point.memory.kind, mark, point.memory.name));
        }
        return icon;
    }

    private Bitmap icon(MapContent.Station station) {
        String symbol = AprsSymbolIcons.of(station.symbol);
        // A made-up station says so on the map itself, not only once it is tapped.
        String label = station.simulated
            ? station.label() + " · " + activity.getString(R.string.simulator) : station.label();
        String key = "station " + symbol + ' ' + label;
        Bitmap icon = icons.get(key);
        if (icon == null) icons.put(key, icon = MarkerBitmaps.station(activity, symbol, label));
        return icon;
    }

    private Bitmap clusterIcon(int count) {
        String key = "cluster " + count;
        Bitmap icon = icons.get(key);
        if (icon == null) icons.put(key, icon = MarkerBitmaps.cluster(activity, count));
        return icon;
    }

    private Bitmap ownIcon() {
        Bitmap icon = icons.get("own");
        if (icon == null) icons.put("own", icon = MarkerBitmaps.own(activity));
        return icon;
    }

    private static String mark(MapContent.Module module) {
        if (module == null) return "•";
        return module == MapContent.Module.VHF ? "2m" : "70";
    }

    /** What can be seen and a little around it, so that a short pan shows its markers at once. */
    private MapContent.Frame viewport() {
        MapContent.Frame visible = engine.visible();
        if (visible == null) return null;
        return MapContent.Frame.around(Arrays.asList(new double[] {visible.south, visible.west},
            new double[] {visible.north, visible.east}));
    }

    private static boolean inView(MapContent.Frame viewport, double latitude, double longitude) {
        return viewport == null || viewport.contains(latitude, longitude);
    }

    /** Only what is in view gets an image, and the map hears of it only if something changed. */
    private void drawMarkers() {
        List<MapClusters.Item> items = new ArrayList<>();
        Map<String, Object> byId = new HashMap<>();
        for (MapContent.Point point : points) {
            String id = MEMORY + point.memory.memoryId;
            items.add(new MapClusters.Item(id, point.latitude, point.longitude));
            byId.put(id, point);
        }
        for (MapContent.Station station : stations) {
            String id = STATION + station.id;
            items.add(new MapClusters.Item(id, station.latitude, station.longitude));
            byId.put(id, station);
        }
        clusters.clear();
        MapContent.Frame viewport = viewport();
        List<MapEngine.Marker> markers = new ArrayList<>();
        int number = 0;
        for (MapClusters.Cluster cluster : MapClusters.of(items, zoom, CLUSTER_DP)) {
            String clusterId = CLUSTER + number++;
            if (!inView(viewport, cluster.latitude, cluster.longitude)) continue;
            if (cluster.items.size() == 1) {
                MapClusters.Item item = cluster.items.get(0);
                Object shown = byId.get(item.id);
                Bitmap icon = shown instanceof MapContent.Point ? icon((MapContent.Point) shown)
                    : icon((MapContent.Station) shown);
                markers.add(new MapEngine.Marker(item.id, item.latitude, item.longitude, icon));
            } else {
                clusters.put(clusterId, cluster);
                markers.add(new MapEngine.Marker(clusterId, cluster.latitude, cluster.longitude,
                    clusterIcon(cluster.items.size())));
            }
        }
        if (position != null && mayLocate()) {
            markers.add(new MapEngine.Marker(OWN, position[0], position[1], ownIcon()));
        }
        StringBuilder signature = new StringBuilder();
        for (MapEngine.Marker marker : markers) {
            signature.append(marker.id).append(' ').append(marker.latitude).append(' ').append(marker.longitude)
                .append(' ').append(System.identityHashCode(marker.icon)).append(';');
        }
        if (signature.toString().equals(drawn)) return;
        drawn = signature.toString();
        engine.setMarkers(markers);
    }

    private MapContent.Frame frame() {
        List<double[]> places = new ArrayList<>();
        for (MapContent.Point point : points) places.add(new double[] {point.latitude, point.longitude});
        for (MapContent.Station station : stations) places.add(new double[] {station.latitude, station.longitude});
        if (position != null) places.add(position);
        return MapContent.Frame.around(places);
    }

    /** All points and our position, when they change, until the map is moved by hand. */
    private void frameAnew() {
        Set<String> ids = new java.util.TreeSet<>();
        for (MapContent.Point point : points) ids.add(MEMORY + point.memory.memoryId);
        for (MapContent.Station station : stations) ids.add(STATION + station.id);
        String key = ids + " " + (position != null);
        MapContent.Frame frame = frame();
        if (movedByHand || frame == null || key.equals(framed)) return;
        framed = key;
        frame(frame);
    }

    private void frame(MapContent.Frame frame) {
        Configuration configuration = activity.getResources().getConfiguration();
        float density = activity.getResources().getDisplayMetrics().density;
        View holder = activity.findViewById(R.id.mapHolder);
        engine.frame(frame, MapContent.Insets.of(configuration.screenHeightDp < LOW_DP,
            Math.round(holder.getWidth() / density), Math.round(holder.getHeight() / density)));
    }

    private void showAll() {
        movedByHand = false;
        MapContent.Frame frame = frame();
        if (engine != null && frame != null) frame(frame);
    }

    // Taps

    private void tap(String markerId) {
        MapClusters.Cluster cluster = clusters.get(markerId);
        if (cluster == null) {
            if (!OWN.equals(markerId)) select(markerId);
        } else if (cluster.splits(MapStyle.MAX_ZOOM, CLUSTER_DP)) {
            List<double[]> places = new ArrayList<>();
            for (MapClusters.Item item : cluster.items) places.add(new double[] {item.latitude, item.longitude});
            movedByHand = true;
            frame(MapContent.Frame.around(places));
        } else {
            choose(cluster);
        }
    }

    /** Points at the same place cannot be zoomed apart: they are named to choose from. */
    private void choose(MapClusters.Cluster cluster) {
        String[] names = new String[cluster.items.size()];
        for (int i = 0; i < names.length; i++) {
            String id = cluster.items.get(i).id;
            names[i] = id.startsWith(MEMORY) ? point(id).memory.name : station(id).label();
        }
        new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_KV4PHT_MapDialog)
            .setTitle(R.string.map_cluster_title)
            .setItems(names, (dialog, which) -> select(cluster.items.get(which).id))
            .show();
    }

    private void select(String id) {
        selected = id;
        showCard(options.asList || engineFailed);
    }

    private MapContent.Point point(String id) {
        for (MapContent.Point point : points) {
            if ((MEMORY + point.memory.memoryId).equals(id)) return point;
        }
        return null;
    }

    private MapContent.Station station(String id) {
        for (MapContent.Station station : stations) {
            if ((STATION + station.id).equals(id)) return station;
        }
        return null;
    }

    private void showCard(boolean asList) {
        MapContent.Point point = selected == null || asList ? null : point(selected);
        MapContent.Station station = selected == null || asList ? null : station(selected);
        visible(R.id.mapCard, point != null || station != null);
        if (point == null && station == null) return;
        MaterialButton action = activity.findViewById(R.id.mapCardAction);
        View chat = activity.findViewById(R.id.mapCardChat);
        if (point != null) {
            card(point.memory.name, details(point), point.memory.comment);
            action.setText(R.string.map_tune);
            action.setVisibility(point.tunable ? View.VISIBLE : View.GONE);
            action.setOnClickListener(view -> tune(point.memory));
            chat.setVisibility(View.GONE);
        } else {
            card(station.label(), details(station), station.event.getComment());
            action.setText(R.string.map_packets);
            action.setVisibility(View.VISIBLE);
            action.setOnClickListener(view -> host.showPackets(station.event.getFromCallsign()));
            chat.setVisibility(MapContent.offersChat(station, host.callsign()) ? View.VISIBLE : View.GONE);
            chat.setOnClickListener(view -> host.openChat(station.event.getFromCallsign()));
        }
    }

    private void card(String title, String details, String comment) {
        activity.<TextView>findViewById(R.id.mapCardTitle).setText(title);
        activity.<TextView>findViewById(R.id.mapCardDetails).setText(details);
        activity.<TextView>findViewById(R.id.mapCardComment).setText(comment);
        visible(R.id.mapCardComment, comment != null && !comment.isEmpty());
    }

    private void tune(ChannelMemory memory) {
        host.tune(memory);
        // The frequency is not on this page, so it says that it happened.
        Snackbar.make(activity.findViewById(R.id.mainTopLevelLayout),
            activity.getString(R.string.map_tuned, memory.name), Snackbar.LENGTH_SHORT).show();
    }

    // Texts

    private Locale locale() {
        return activity.getResources().getConfiguration().getLocales().get(0);
    }

    private String distance(MapContent.Place place) {
        if (place.distance == null) return null;
        String distance = units.distance(place.distance, locale());
        return place.direction == null ? distance
            : distance + " " + activity.getResources().getStringArray(R.array.aprs_compass)[place.direction];
    }

    private static String join(String separator, String... parts) {
        StringBuilder joined = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isEmpty()) continue;
            joined.append(joined.length() == 0 ? "" : separator).append(part);
        }
        return joined.toString();
    }

    private String band(MapContent.Module module) {
        if (module == null) return null;
        return activity.getString(module == MapContent.Module.VHF ? R.string.band_2m : R.string.band_70cm);
    }

    private String details(MapContent.Point point) {
        return join(" · ", activity.getString(MemoryKinds.name(point.memory.kind)),
            point.memory.frequency + " " + activity.getString(R.string.mhz), band(point.module), distance(point));
    }

    private String details(MapContent.Station station) {
        int type = station.event.getType();
        int name = type == AprsEvent.OBJECT_TYPE ? R.string.map_type_object
            : type == AprsEvent.WEATHER_TYPE ? R.string.map_type_weather : R.string.map_type_position;
        long heardAt = station.event.getLastSeenMs();
        return join(" · ", station.simulated ? activity.getString(R.string.simulator) : null,
            activity.getString(name),
            DateUtils.getRelativeTimeSpanString(heardAt, Math.max(heardAt, clock.getAsLong()),
                DateUtils.MINUTE_IN_MILLIS).toString(),
            distance(station));
    }

    // List

    /** A heading, a memory or a station. */
    private static final class Entry {
        final int heading;
        final MapContent.Point point;
        final MapContent.Station station;

        Entry(int heading, MapContent.Point point, MapContent.Station station) {
            this.heading = heading;
            this.point = point;
            this.station = station;
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        /** The accessibility action of the row's earlier station. */
        private int chatAction = View.NO_ID;

        Holder(View view) {
            super(view);
        }
    }

    private final class Rows extends RecyclerView.Adapter<Holder> {
        private final List<Entry> entries = new ArrayList<>();

        @SuppressLint("NotifyDataSetChanged")
        void show(List<MapContent.Point> memories, List<MapContent.Station> heardStations) {
            entries.clear();
            if (!memories.isEmpty()) entries.add(new Entry(R.string.map_memories_heading, null, null));
            for (MapContent.Point point : memories) entries.add(new Entry(0, point, null));
            if (!heardStations.isEmpty()) entries.add(new Entry(R.string.map_stations_heading, null, null));
            for (MapContent.Station station : heardStations) entries.add(new Entry(0, null, station));
            notifyDataSetChanged();
        }

        @Override public int getItemCount() {
            return entries.size();
        }

        @Override public int getItemViewType(int position) {
            return entries.get(position).heading != 0 ? 1 : 0;
        }

        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (type == 0) return new Holder(inflater.inflate(R.layout.map_row, parent, false));
            TextView heading = new TextView(parent.getContext(), null, 0, R.style.Widget_KV4PHT_Heading);
            heading.setTextColor(activity.getColor(R.color.primary_deselected));
            heading.setTextSize(16);
            heading.setPadding(0, heading.getPaddingTop(), 0, heading.getPaddingBottom());
            heading.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            ViewCompat.setAccessibilityHeading(heading, true);
            return new Holder(heading);
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int index) {
            Entry entry = entries.get(index);
            View row = holder.itemView;
            if (entry.heading != 0) {
                ((TextView) row).setText(entry.heading);
                return;
            }
            if (holder.chatAction != View.NO_ID) ViewCompat.removeAccessibilityAction(row, holder.chatAction);
            holder.chatAction = View.NO_ID;
            ImageView symbol = row.findViewById(R.id.mapRowSymbol);
            String title;
            String details;
            String comment;
            if (entry.point != null) {
                ChannelMemory memory = entry.point.memory;
                title = memory.name;
                details = details(entry.point);
                comment = memory.comment;
                symbol.setImageBitmap(MarkerBitmaps.memory(activity, memory.kind, mark(entry.point.module), null));
                row.setOnClickListener(view -> tune(memory));
                row.setEnabled(entry.point.tunable);
            } else {
                MapContent.Station station = entry.station;
                title = station.label();
                details = details(station);
                comment = station.event.getComment();
                symbol.setImageBitmap(MarkerBitmaps.station(activity, AprsSymbolIcons.of(station.symbol), null));
                row.setOnClickListener(view -> host.showPackets(station.event.getFromCallsign()));
                row.setEnabled(true);
                if (MapContent.offersChat(station, host.callsign())) {
                    holder.chatAction = ViewCompat.addAccessibilityAction(row,
                        activity.getString(R.string.map_open_chat), (view, arguments) -> {
                            host.openChat(station.event.getFromCallsign());
                            return true;
                        });
                }
            }
            ((TextView) row.findViewById(R.id.mapRowTitle)).setText(title);
            ((TextView) row.findViewById(R.id.mapRowDetails)).setText(details);
            TextView commentView = row.findViewById(R.id.mapRowComment);
            commentView.setText(comment);
            commentView.setVisibility(comment == null || comment.isEmpty() ? View.GONE : View.VISIBLE);
            row.setContentDescription(join(", ", title, details.replace(" · ", ", "), comment));
            // What a tap does.
            ViewCompat.replaceAccessibilityAction(row,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                activity.getString(entry.point != null ? R.string.map_tap_tunes : R.string.map_tap_packets), null);
        }
    }
}
