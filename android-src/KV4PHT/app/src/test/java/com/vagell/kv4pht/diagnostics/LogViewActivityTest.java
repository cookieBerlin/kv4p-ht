package com.vagell.kv4pht.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.widget.ListView;
import com.vagell.kv4pht.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LogViewActivityTest {
    @Test public void theFileIsReadAwayFromTheScreen() throws Exception {
        DiagnosticLog.log("app", "earlier");

        LogViewActivity activity =
            Robolectric.buildActivity(LogViewActivity.class).create().start().get();
        ListView lines = activity.findViewById(R.id.logLines);
        assertEquals(0, lines.getAdapter().getCount());

        for (int i = 0; i < 100 && lines.getAdapter().getCount() == 0; i++) {
            Thread.sleep(20);
            ShadowLooper.idleMainLooper();
        }
        assertTrue(lines.getAdapter().getCount() > 0);
    }
}
