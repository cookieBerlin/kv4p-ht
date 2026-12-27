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

import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.widget.LinearLayoutCompat;
import android.content.res.Configuration;
import com.vagell.kv4pht.R;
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
}
