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
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppSetting;
import java.util.HashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** The map as a page of the main screen. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class MapOnMainScreenTest {
    private MainActivity activity;

    @Before public void build() {
        activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setTheme(R.style.Theme_KV4PHT);
        activity.setContentView(R.layout.activity_main);
        ReflectionHelpers.setField(activity, "viewModel",
            new androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(activity.getApplication())
                .create(MainViewModel.class));
        ReflectionHelpers.callInstanceMethod(activity, "setUpMap");
    }

    private void apply(String... pairs) {
        Map<String, String> settings = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) settings.put(pairs[i], pairs[i + 1]);
        ReflectionHelpers.callInstanceMethod(activity, "applyMapSettings",
            ReflectionHelpers.ClassParameter.from(Map.class, settings));
    }

    private BottomNavigationView navigation() {
        return activity.findViewById(R.id.bottomNavigationView);
    }

    private void choose(int item) {
        ReflectionHelpers.callInstanceMethod(activity, "onNavigation",
            ReflectionHelpers.ClassParameter.from(int.class, item));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private int visibility(int id) {
        return activity.findViewById(id).getVisibility();
    }

    @Test public void theMapTakesThePageWithoutFrequencyAndPtt() {
        apply(AppSetting.SETTING_MAP_AS_LIST, "true");
        choose(R.id.map_mode);
        assertEquals(View.VISIBLE, visibility(R.id.mapPage));
        assertEquals(View.GONE, visibility(R.id.frequencyPane));
        assertEquals(View.GONE, visibility(R.id.pttFrame));
        assertEquals(View.GONE, visibility(R.id.memoriesList));
        assertEquals(View.GONE, visibility(R.id.textModeContainer));
        choose(R.id.voice_mode);
        assertEquals(View.GONE, visibility(R.id.mapPage));
        assertEquals(View.VISIBLE, visibility(R.id.frequencyPane));
        assertEquals(View.VISIBLE, visibility(R.id.pttFrame));
        choose(R.id.map_mode);
        choose(R.id.text_chat_mode);
        assertEquals(View.GONE, visibility(R.id.mapPage));
        assertEquals(View.VISIBLE, visibility(R.id.frequencyPane));
        assertEquals(View.VISIBLE, visibility(R.id.textModeContainer));
    }

    @Test public void onALowScreenTheCardStandsBesideTheMap() {
        android.content.res.Configuration low =
            new android.content.res.Configuration(activity.getResources().getConfiguration());
        low.screenHeightDp = 360;
        MapPage page = ReflectionHelpers.getField(activity, "mapPage");
        page.onConfigurationChanged(low);
        android.widget.LinearLayout map = activity.findViewById(R.id.mapPage);
        assertEquals(android.widget.LinearLayout.HORIZONTAL, map.getOrientation());
        low.screenHeightDp = 800;
        page.onConfigurationChanged(low);
        assertEquals(android.widget.LinearLayout.VERTICAL, map.getOrientation());
    }

    @Test public void switchedOffTheMapPageGoes() {
        apply(AppSetting.SETTING_MAP_AS_LIST, "true");
        assertTrue(navigation().getMenu().findItem(R.id.map_mode).isVisible());
        choose(R.id.map_mode);
        apply(AppSetting.SETTING_MAP_ENABLED, "false");
        assertFalse(navigation().getMenu().findItem(R.id.map_mode).isVisible());
        assertEquals(View.GONE, visibility(R.id.mapPage));
        assertEquals(View.VISIBLE, visibility(R.id.memoriesList));
        assertEquals(R.id.voice_mode, navigation().getSelectedItemId());
    }
}
