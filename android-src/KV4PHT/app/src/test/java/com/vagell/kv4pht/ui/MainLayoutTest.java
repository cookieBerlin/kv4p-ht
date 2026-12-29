/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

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
import static org.junit.Assert.assertTrue;

import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.widget.LinearLayoutCompat;
import android.content.res.Configuration;
import com.vagell.kv4pht.R;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import org.robolectric.annotation.GraphicsMode;
import android.view.LayoutInflater;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MainLayoutTest {
    private static MainActivity activity(String qualifiers) {
        RuntimeEnvironment.setQualifiers(qualifiers);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setContentView(R.layout.activity_main);
        MainLayout.apply(activity);
        return activity;
    }

    private static int orientation(MainActivity activity) {
        return activity.<LinearLayoutCompat>findViewById(R.id.mainPane).getOrientation();
    }

    @Test public void uprightPhonesStackFrequencyAndList() {
        assertEquals(LinearLayoutCompat.VERTICAL, orientation(activity("w360dp-h640dp-port")));
    }

    @Test public void lowScreensPutThemSideBySideAndBackAgain() {
        MainActivity activity = activity("w640dp-h360dp-land");
        assertEquals(LinearLayoutCompat.HORIZONTAL, orientation(activity));
        Configuration upright = new Configuration(activity.getResources().getConfiguration());
        upright.screenHeightDp = 800;
        upright.screenWidthDp = 360;
        MainLayout.apply(activity, upright);
        assertEquals(LinearLayoutCompat.VERTICAL, orientation(activity));
        assertEquals(activity.getResources().getDimension(R.dimen.main_frequency_text),
            activity.<TextView>findViewById(R.id.activeFrequency).getTextSize(), 0f);
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = 32)
    @Test public void vfoRowFitsAtLargeText() {
        for (String qualifiers : new String[] {"w320dp-h568dp-port-xhdpi", "w360dp-h640dp-port-xhdpi",
                "w640dp-h360dp-land-xhdpi"}) {
            for (float scale : new float[] {1.0f, 1.3f, 2.0f}) {
                RuntimeEnvironment.setFontScale(scale);
                MainActivity activity = activity(qualifiers);
                View root = activity.findViewById(android.R.id.content);
                float density = activity.getResources().getDisplayMetrics().density;
                int width = (int) (activity.getResources().getConfiguration().screenWidthDp * density);
                int height = (int) (activity.getResources().getConfiguration().screenHeightDp * density);
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, width, height);
                View controls = activity.findViewById(R.id.radioControls);
                for (int id : new int[] {R.id.vfoAButton, R.id.vfoBButton, R.id.stepDownButton,
                        R.id.stepUpButton}) {
                    View button = activity.findViewById(id);
                    Rect bounds = new Rect(0, 0, button.getWidth(), button.getHeight());
                    ((ViewGroup) controls).offsetDescendantRectToMyCoords(button, bounds);
                    String what = qualifiers + " x" + scale + " " + bounds;
                    assertTrue(what, bounds.left >= 0 && bounds.right <= controls.getWidth());
                    assertTrue(what, button.getWidth() >= 48 * density);
                }
            }
        }
    }

    @Test public void theBarOfALowScreenKeepsItsFullHeightAndIcons() {
        MainActivity activity = activity("w640dp-h360dp-land");
        BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigationView);
        assertEquals(activity.getResources().getDimensionPixelSize(R.dimen.main_nav_height),
            navigation.getLayoutParams().height);
        assertTrue(navigation.getItemIconSize() > 0);
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = 32)
    @Test public void theMemoryListKeepsAFullRowAtEverySize() {
        List<String> tooLow = new ArrayList<>();
        for (String qualifiers : new String[] {"w320dp-h568dp-port-xhdpi", "w360dp-h640dp-port-xhdpi",
                "w640dp-h360dp-land-xhdpi"}) {
            for (float scale : new float[] {1.0f, 1.3f, 2.0f}) {
                RuntimeEnvironment.setFontScale(scale);
                MainActivity activity = activity(qualifiers);
                // The tallest the controls below the list get.
                TextView tone = activity.findViewById(R.id.toneButton);
                tone.setVisibility(View.VISIBLE);
                tone.setText(activity.getString(R.string.access_tone_button, 1750));
                View root = activity.findViewById(android.R.id.content);
                float density = activity.getResources().getDisplayMetrics().density;
                int width = (int) (activity.getResources().getConfiguration().screenWidthDp * density);
                int height = (int) (activity.getResources().getConfiguration().screenHeightDp * density);
                for (int pass = 0; pass < 2; pass++) {
                    root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                    root.layout(0, 0, width, height);
                }
                ViewGroup list = activity.findViewById(R.id.memoriesList);
                View row = LayoutInflater.from(activity).inflate(R.layout.memory_row,
                    new android.widget.FrameLayout(activity), false);
                row.measure(View.MeasureSpec.makeMeasureSpec(list.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                if (list.getHeight() < row.getMeasuredHeight()) {
                    tooLow.add(qualifiers + " x" + scale + ": list " + list.getHeight() / density
                        + "dp, row " + row.getMeasuredHeight() / density + "dp");
                }
            }
        }
        assertEquals(List.of(), tooLow);
    }

    @Test public void aMemoryNameMayTakeTwoLines() {
        MainActivity activity = activity("w360dp-h640dp-port");
        View row = LayoutInflater.from(activity).inflate(R.layout.memory_row,
            new android.widget.FrameLayout(activity), false);
        assertEquals(2, row.<TextView>findViewById(R.id.memoryName).getMaxLines());
    }
}
