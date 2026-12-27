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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Looper;
import android.view.View;
import android.widget.CheckBox;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;
import androidx.room.Room;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.AprsPositions;
import com.vagell.kv4pht.data.ChannelMemory;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

/** The map page: map and list, what a tap offers, consent for tiles and our own position. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32, qualifiers = "en-rGB")
public class MapPageTest {
    private static final long NOW = 10_000_000L;

    /** Stands for the map library, which needs a device. */
    static final class FakeEngine implements MapEngine {
        final View view;
        Listener listener;
        Boolean tiles;
        List<Marker> markers = new ArrayList<>();
        final List<MapContent.Frame> frames = new ArrayList<>();
        final List<String> calls = new ArrayList<>();
        double zoom = 8;
        MapContent.Frame visible;
        MapContent.Insets insets;
        int drawn;

        FakeEngine(Context context) {
            view = new View(context);
        }

        @Override public View view() {
            return view;
        }
        @Override public void setTiles(boolean shown) {
            tiles = shown;
        }
        @Override public void setMarkers(List<Marker> shown) {
            markers = shown;
            drawn++;
        }
        @Override public void frame(MapContent.Frame frame, MapContent.Insets clear) {
            frames.add(frame);
            insets = clear;
        }
        @Override public void centre(double latitude, double longitude) {
            calls.add("centre " + latitude + " " + longitude);
        }
        @Override public MapContent.Frame visible() {
            return visible;
        }
        @Override public double zoom() {
            return zoom;
        }
        @Override public void onStart() {
            calls.add("start");
        }
        @Override public void onResume() {
            calls.add("resume");
        }
        @Override public void onPause() {
            calls.add("pause");
        }
        @Override public void onStop() {
            calls.add("stop");
        }
        @Override public void onDestroy() {
            calls.add("destroy");
        }
        @Override public void onLowMemory() {
            calls.add("lowMemory");
        }

        List<String> ids() {
            List<String> ids = new ArrayList<>();
            for (Marker marker : markers) ids.add(marker.id);
            return ids;
        }
    }

    private MainActivity activity;
    private AppDatabase database;
    private MapPage page;
    private FakeEngine engine;
    private final List<String> actions = new ArrayList<>();
    private final List<ChannelMemory> memories = new ArrayList<>();
    private float[] receivable;
    private boolean aprs = true;

    @Before public void build() {
        activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setTheme(R.style.Theme_KV4PHT);
        activity.setContentView(R.layout.activity_main);
        database = Room.inMemoryDatabaseBuilder(activity, AppDatabase.class).allowMainThreadQueries().build();
        ChannelMemory repeater = MapContentTest.memory("Hill repeater", "145.6000",
            ChannelMemory.KIND_REPEATER, 49.1, -72.0);
        repeater.memoryId = 1;
        repeater.comment = "Needs 88.5 Hz";
        ChannelMemory uhf = MapContentTest.memory("City repeater", "439.1000",
            ChannelMemory.KIND_REPEATER, 49.6, -72.0);
        uhf.memoryId = 2;
        memories.addAll(Arrays.asList(repeater, uhf));
        page = new MapPage(activity, new MapPage.Host() {
            @Override public String callsign() {
                return "N0CALL";
            }
            @Override public boolean aprsEnabled() {
                return aprs;
            }
            @Override public MapContent.Module radioModule() {
                return receivable == null ? null : MapContent.Module.VHF;
            }
            @Override public float[] receivableRange() {
                return receivable;
            }
            @Override public List<ChannelMemory> memories() {
                return memories;
            }
            @Override public void tune(ChannelMemory memory) {
                actions.add("tune " + memory.name);
            }
            @Override public void showPackets(String callsign) {
                actions.add("packets " + callsign);
            }
            @Override public void openChat(String callsign) {
                actions.add("chat " + callsign);
            }
            @Override public void requestLocation(Runnable granted) {
                actions.add("location");
            }
        }, database, (context, listener) -> {
            engine = new FakeEngine(context);
            engine.listener = listener;
            return engine;
        }, Runnable::run, () -> NOW);
    }

    @After public void close() {
        page.close();
        database.close();
    }

    private void settings(String... pairs) {
        Map<String, String> settings = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) settings.put(pairs[i], pairs[i + 1]);
        page.applySettings(settings);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void show() {
        page.setShown(true);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void station(String from, double latitude) {
        AprsEvent event = AprsEvent.builder().type(AprsEvent.POSITION_TYPE).fromCallsign(from)
            .positionLat(latitude).positionLong(-72).lastSeenMs(NOW - 60_000).comment("Mobile").build();
        page.show(Arrays.asList(new AprsPositions.Heard(event, false, "/>")));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private <T extends View> T view(int id) {
        return activity.findViewById(id);
    }

    private String text(int id) {
        return this.<TextView>view(id).getText().toString();
    }

    private void tap(int id) {
        view(id).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private String stored(String key) {
        return database.appSettingDao().getByName(key) == null ? null
            : database.appSettingDao().getByName(key).value;
    }

    private AlertDialog dialog() {
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    private void listMode() {
        settings(AppSetting.SETTING_MAP_AS_LIST, "true", AppSetting.SETTING_APRS_UNITS, "metric");
        show();
    }

    private RecyclerView laidOutList() {
        RecyclerView list = view(R.id.mapList);
        list.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1000, 4000);
        return list;
    }

    private View row(String text) {
        RecyclerView list = laidOutList();
        for (int i = 0; i < list.getChildCount(); i++) {
            CharSequence description = list.getChildAt(i).getContentDescription();
            if (description != null && description.toString().contains(text)) return list.getChildAt(i);
        }
        return null;
    }

    @Test public void theUserIsAskedBeforeTheFirstTileAndNothingIsLoadedMeanwhile() {
        settings();
        show();
        assertEquals(Boolean.FALSE, engine.tiles);
        assertNotNull(dialog());
        assertTrue(dialog().<TextView>findViewById(android.R.id.message).getText().toString().contains("IP address"));
        assertEquals(View.GONE, view(R.id.mapAttribution).getVisibility());
        dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Boolean.TRUE, engine.tiles);
        assertEquals("true", stored(AppSetting.SETTING_MAP_TILES));
        assertEquals(View.VISIBLE, view(R.id.mapAttribution).getVisibility());
        assertTrue(text(R.id.mapAttribution).contains("OpenStreetMap contributors"));
    }

    @Test public void refusedTilesStayOffAndCanBeAskedForAgain() {
        settings();
        show();
        dialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("false", stored(AppSetting.SETTING_MAP_TILES));
        assertEquals(Boolean.FALSE, engine.tiles);
        assertEquals(View.VISIBLE, view(R.id.mapLoadTiles).getVisibility());
        ShadowDialog.reset();
        page.setShown(false);
        show();
        assertNull(ShadowDialog.getLatestDialog());
        tap(R.id.mapLoadTiles);
        assertNotNull(dialog());
    }

    @Test public void theListAsksForNoTilesAndNeedsNoMap() {
        settings();
        page.setShown(false);
        settings(AppSetting.SETTING_MAP_AS_LIST, "true");
        show();
        assertNull(engine);
        assertNull(ShadowDialog.getLatestDialog());
        assertEquals(View.VISIBLE, view(R.id.mapList).getVisibility());
    }

    @Test public void theMapShowsTheMemoriesAndStationsAndFramesThem() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        engine = null;
        show();
        station("N1CALL", 49.3);
        engine.listener.onCameraIdle(14);
        assertEquals(Arrays.asList("memory:1", "memory:2", "station:N1CALL"), engine.ids());
        assertFalse(engine.frames.isEmpty());
        int framed = engine.frames.size();
        engine.listener.onMovedByHand();
        station("N2CALL", 49.4);
        assertEquals(framed, engine.frames.size());
        tap(R.id.mapShowAll);
        assertEquals(framed + 1, engine.frames.size());
    }

    @Test public void markersThatCoverEachOtherBecomeOneAndATapZoomsIn() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        station("N1CALL", 49.1001);
        engine.listener.onCameraIdle(3);
        assertEquals(1, engine.markers.size());
        int framed = engine.frames.size();
        engine.listener.onTap(engine.markers.get(0).id);
        assertEquals(framed + 1, engine.frames.size());
    }

    @Test public void aTapOnAMemoryShowsItAndTunesOnlyWithARadio() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        engine.listener.onCameraIdle(14);
        engine.listener.onTap("memory:1");
        assertEquals(View.VISIBLE, view(R.id.mapCard).getVisibility());
        assertEquals("Hill repeater", text(R.id.mapCardTitle));
        assertTrue(text(R.id.mapCardDetails).contains("145.6000 MHz"));
        assertTrue(text(R.id.mapCardDetails).contains("Repeater"));
        assertEquals("Needs 88.5 Hz", text(R.id.mapCardComment));
        assertEquals(View.GONE, view(R.id.mapCardAction).getVisibility());
        receivable = new float[] {134f, 174f};
        page.refresh();
        assertEquals("Tune", text(R.id.mapCardAction));
        tap(R.id.mapCardAction);
        assertEquals(Arrays.asList("tune Hill repeater"), actions);
        tap(R.id.mapCardClose);
        assertEquals(View.GONE, view(R.id.mapCard).getVisibility());
    }

    @Test public void aTapOnAStationLeadsToItsPacketsAndChat() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        station("N1CALL", 49.3);
        engine.listener.onCameraIdle(14);
        engine.listener.onTap("station:N1CALL");
        assertEquals("N1CALL", text(R.id.mapCardTitle));
        assertTrue(text(R.id.mapCardDetails).contains("Position"));
        assertEquals("Mobile", text(R.id.mapCardComment));
        tap(R.id.mapCardAction);
        tap(R.id.mapCardChat);
        assertEquals(Arrays.asList("packets N1CALL", "chat N1CALL"), actions);
    }

    @Test public void theListNamesEveryPointForTalkBackWithItsDistance() {
        listMode();
        station("N1CALL", 49.3);
        page.setPosition(49, -72);
        shadowOf(Looper.getMainLooper()).idle();
        View hill = row("Hill repeater");
        assertNotNull(hill);
        String spoken = hill.getContentDescription().toString();
        assertTrue(spoken, spoken.contains("Repeater"));
        assertTrue(spoken, spoken.contains("145.6000 MHz"));
        assertTrue(spoken, spoken.contains("11.1 km N"));
        assertTrue(spoken, spoken.contains("Needs 88.5 Hz"));
        assertFalse(hill.isEnabled());
        receivable = new float[] {134f, 174f};
        page.refresh();
        row("Hill repeater").performClick();
        row("N1CALL").performClick();
        assertEquals(Arrays.asList("tune Hill repeater", "packets N1CALL"), actions);
    }

    @Test public void anEmptyListSaysWhy() {
        memories.clear();
        listMode();
        assertEquals(View.VISIBLE, view(R.id.mapEmpty).getVisibility());
        assertTrue(text(R.id.mapEmpty).contains("Nothing on the map"));
    }

    @Test public void theSwitchBetweenMapAndListIsKept() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        tap(R.id.mapModeList);
        assertEquals("true", stored(AppSetting.SETTING_MAP_AS_LIST));
        assertEquals(View.VISIBLE, view(R.id.mapList).getVisibility());
        assertEquals(View.GONE, view(R.id.mapShowAll).getVisibility());
        tap(R.id.mapModeMap);
        assertEquals(View.GONE, view(R.id.mapList).getVisibility());
    }

    @Test public void theLayersChangeWhatIsShownAndAreKept() {
        listMode();
        station("N1CALL", 49.3);
        BottomSheetDialog sheet = page.showLayers();
        sheet.<CheckBox>findViewById(R.id.mapLayerRepeaters).setChecked(false);
        sheet.<CheckBox>findViewById(R.id.mapLayerStations).setChecked(false);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(row("Hill repeater"));
        assertNull(row("N1CALL"));
        assertEquals("BEACONS", stored(AppSetting.SETTING_MAP_LAYERS));
    }

    @Test public void withoutAprsTheStationsAndTheirSettingsGo() {
        aprs = false;
        listMode();
        station("N1CALL", 49.3);
        assertNull(row("N1CALL"));
        assertEquals(View.GONE, page.showLayers().findViewById(R.id.mapStationSection).getVisibility());
    }

    @Test public void ourPositionIsOnlyAskedForWithTheButton() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        assertTrue(actions.isEmpty());
        assertEquals(View.VISIBLE, view(R.id.mapMyPosition).getVisibility());
        tap(R.id.mapMyPosition);
        assertEquals(Arrays.asList("location"), actions);
    }

    @Test public void withAccessTheButtonCentresOnUs() {
        shadowOf(activity.getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        page.setPosition(49, -72);
        shadowOf(Looper.getMainLooper()).idle();
        engine.listener.onCameraIdle(14);
        assertTrue(engine.ids().contains("own"));
        tap(R.id.mapMyPosition);
        assertTrue(engine.calls.contains("centre 49.0 -72.0"));
        assertTrue(actions.isEmpty());
    }

    @Test public void theStationsComeFromTheStoredPackets() {
        com.vagell.kv4pht.data.AprsPositionsTest.storePosition(database, "N5CALL", NOW - 1000);
        listMode();
        assertNotNull(row("N5CALL"));
    }

    @Test public void aMapThatCannotBeMadeLeavesTheList() {
        page.close();
        page = new MapPage(activity, page.host(), database, (context, listener) -> {
            throw new UnsatisfiedLinkError("no library for this processor");
        }, Runnable::run, () -> NOW);
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        assertEquals(View.VISIBLE, view(R.id.mapList).getVisibility());
        assertEquals(View.GONE, view(R.id.mapModeToggle).getVisibility());
    }

    @Test public void theEngineFollowsThePage() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        page.close();
        assertTrue(engine.calls.contains("destroy"));
    }

    private void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
    }

    @Test public void framingKeepsClearOfTheControls() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        assertNotNull(engine.insets);
        assertTrue(engine.insets.bottom > 100);
    }

    @Test public void withdrawingConsentOnTheListStopsTheTiles() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        tap(R.id.mapModeList);
        BottomSheetDialog sheet = page.showLayers();
        sheet.<android.widget.Switch>findViewById(R.id.mapTilesSwitch).setChecked(false);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Boolean.FALSE, engine.tiles);
    }

    @Test public void consentWithdrawnElsewhereStopsTheTilesOfAHiddenMap() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        page.setShown(false);
        settings(AppSetting.SETTING_MAP_TILES, "false");
        assertEquals(Boolean.FALSE, engine.tiles);
    }

    @Test public void onlyWhatIsInViewIsDrawn() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        engine.visible = MapContent.Frame.around(Arrays.asList(new double[] {49.1, -72}));
        engine.listener.onCameraIdle(14);
        assertEquals(Arrays.asList("memory:1"), engine.ids());
        engine.visible = MapContent.Frame.around(Arrays.asList(new double[] {49.6, -72}));
        engine.listener.onCameraIdle(14);
        assertEquals(Arrays.asList("memory:2"), engine.ids());
    }

    @Test public void iconsAreReusedAndAnUnchangedMapIsNotDrawnAgain() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        engine.listener.onCameraIdle(14);
        Object icon = engine.markers.get(0).icon;
        int drawn = engine.drawn;
        page.refresh();
        engine.listener.onCameraIdle(14);
        assertEquals(drawn, engine.drawn);
        station("N1CALL", 49.3);
        assertEquals(drawn + 1, engine.drawn);
        assertTrue(icon == engine.markers.get(0).icon);
    }

    @Test public void packetsInQuickSuccessionAreReadOnce() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        engine.listener.onCameraIdle(14);
        int drawn = engine.drawn;
        com.vagell.kv4pht.data.AprsPositionsTest.storePosition(database, "N5CALL", NOW - 1000);
        for (int i = 0; i < 5; i++) page.onPackets();
        assertFalse(engine.ids().contains("station:N5CALL"));
        assertEquals(drawn, engine.drawn);
        idle(1000);
        assertTrue(engine.ids().contains("station:N5CALL"));
        assertEquals(drawn + 1, engine.drawn);
    }

    @Test public void switchingThePageOffReleasesTheMap() {
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        FakeEngine first = engine;
        settings(AppSetting.SETTING_MAP_ENABLED, "false");
        page.setShown(false);
        assertTrue(first.calls.contains("destroy"));
        assertEquals(0, this.<android.widget.FrameLayout>view(R.id.mapHolder).getChildCount());
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        assertTrue(engine != first);
    }

    @Test public void theAttributionCanBeHit() {
        assertTrue(view(R.id.mapAttribution).getMinimumHeight()
            >= 48 * activity.getResources().getDisplayMetrics().density - 1);
    }

    @Test public void aboutTheMapNamesTheDataLicenceAndTheNoticesOfTheLibrary() {
        assertTrue(activity.getString(R.string.map_about_text, "").contains("ODbL"));
        String notices = new java.util.Scanner(activity.getResources().openRawResource(R.raw.maplibre_license),
            "UTF-8").useDelimiter("\\A").next();
        assertTrue(notices.contains("Boost"));
        assertTrue(notices.contains("FreeType"));
    }

    @Test public void aSimulatedStationIsMarkedInTheListAndOnItsCard() {
        AprsEvent event = AprsEvent.builder().type(AprsEvent.POSITION_TYPE).fromCallsign("N9CALL")
            .positionLat(49.3).positionLong(-72).lastSeenMs(NOW - 60_000).build();
        settings(AppSetting.SETTING_MAP_TILES, "true");
        show();
        page.show(Arrays.asList(new AprsPositions.Heard(event, false, "/>", true)));
        engine.listener.onCameraIdle(14);
        engine.listener.onTap("station:N9CALL");
        assertTrue(text(R.id.mapCardDetails).startsWith("Simulator"));
        tap(R.id.mapModeList);
        assertTrue(row("N9CALL").getContentDescription().toString().contains("Simulator"));
    }
}
