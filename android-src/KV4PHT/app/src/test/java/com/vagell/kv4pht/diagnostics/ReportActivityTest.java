package com.vagell.kv4pht.diagnostics;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;
import com.vagell.kv4pht.R;
import java.io.File;
import java.io.IOException;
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
public class ReportActivityTest {
    private static File leftover() throws IOException {
        File directory = new File(RuntimeEnvironment.getApplication().getCacheDir(), "reports");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        File file = new File(directory, "kv4p-problem-report.txt");
        assertTrue(file.createNewFile() || file.exists());
        return file;
    }

    @Test public void theSharedFileOfLastTimeGoes() throws Exception {
        File file = leftover();
        assertTrue(file.setLastModified(System.currentTimeMillis() - 2 * 3_600_000L));

        Robolectric.buildActivity(ReportActivity.class).create().get();

        assertFalse(file.exists());
    }

    @Test public void aFileJustSharedStaysForItsReader() throws Exception {
        File file = leftover();

        Robolectric.buildActivity(ReportActivity.class).create().get();

        assertTrue(file.exists());
    }

    @Test public void leavingWhileTheLogIsDeletedIsHarmless() throws Exception {
        ActivityController<ReportActivity> controller =
            Robolectric.buildActivity(ReportActivity.class).create().start().resume().visible();
        ShadowLooper.idleMainLooper();
        File file = leftover();

        controller.get().findViewById(R.id.deleteLogButton).performClick();
        // Wait for the deletion; its reload then waits for the main thread.
        for (int i = 0; i < 100 && file.exists(); i++) Thread.sleep(50);
        controller.pause().stop().destroy();
        ShadowLooper.idleMainLooper();

        assertFalse(file.exists());
    }
}
