/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program. If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.view.View;
import com.vagell.kv4pht.R;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ImportMemoriesActivityTest {
    private static final String CSV =
        "Output Freq,Input Freq,Offset,Uplink Tone,Downlink Tone,Call,Location,Region,Country,Use,Modes\n"
        + "145.6000,145.0000,-0.6000,71.9,,N0CALL,Example Village,Region,XX,OPEN,FM\n";

    private static ActivityController<ImportMemoriesActivity> screen(Bundle state) {
        return Robolectric.buildActivity(ImportMemoriesActivity.class,
            ImportMemoriesActivity.intent(RuntimeEnvironment.getApplication(), false)).create(state);
    }

    private static Object field(ImportMemoriesActivity activity, String name) throws Exception {
        Field field = ImportMemoriesActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(activity);
    }

    /** Waits until the background work queued so far has reported back. */
    private static void settle(ImportMemoriesActivity activity) throws Exception {
        ((ExecutorService) field(activity, "executor")).submit(() -> { }).get(10, TimeUnit.SECONDS);
        ShadowLooper.idleMainLooper();
    }

    @Test public void theFileIsNotReadOnTheMainThread() throws Exception {
        ImportMemoriesActivity activity = screen(null).get();

        activity.show("list.csv", CSV, new ArrayList<>(), true);
        assertNull(field(activity, "preview"));
        View button = activity.findViewById(R.id.importButton);
        assertFalse(button.isEnabled());

        settle(activity);
        assertTrue(button.isEnabled());
    }

    @Test public void aRecreatedScreenDoesNotImportAgain() throws Exception {
        ActivityController<ImportMemoriesActivity> controller = screen(null);
        ImportMemoriesActivity activity = controller.get();
        activity.show("list.csv", CSV, new ArrayList<>(), true);
        settle(activity);

        activity.findViewById(R.id.importButton).performClick();
        Bundle state = new Bundle();
        controller.saveInstanceState(state);

        assertTrue(screen(state).get().isFinishing());
    }
}
