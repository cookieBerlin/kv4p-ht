package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.widget.TextView;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.ShadowLooper;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.diagnostics.ReportActivity;
import com.vagell.kv4pht.radio.RadioAudioService;

/** Data of a newer version of the app is not opened, not changed and explained. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NewerDataTest {
    private final Context context = RuntimeEnvironment.getApplication();

    private File database(int version) {
        File file = context.getDatabasePath("kv4pht-db");
        context.deleteDatabase(file.getName());
        file.getParentFile().mkdirs();
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            database.execSQL("CREATE TABLE channel_memories (name TEXT)");
            database.execSQL("INSERT INTO channel_memories VALUES ('Kept')");
            database.setVersion(version);
        }
        return file;
    }

    private static void assertUntouched(File file) {
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null);
             Cursor rows = database.rawQuery("SELECT name FROM channel_memories", null)) {
            assertEquals(1000, database.getVersion());
            assertEquals(1, rows.getCount());
        }
    }

    @Test public void onlyANewerDatabaseCounts() {
        assertFalse(AppDatabase.isFromNewerVersion(context));
        database(AppDatabase.VERSION);
        assertFalse(AppDatabase.isFromNewerVersion(context));
        File file = database(1000);
        assertTrue(AppDatabase.isFromNewerVersion(context));
        assertUntouched(file);
    }

    @Test public void aDamagedFileIsNotDeleted() throws Exception {
        File file = context.getDatabasePath("kv4pht-db");
        file.getParentFile().mkdirs();
        byte[] content = "not a database, but maybe someone's data".getBytes(StandardCharsets.UTF_8);
        Files.write(file.toPath(), content);
        assertFalse(AppDatabase.isFromNewerVersion(context));
        assertEquals(content.length, Files.readAllBytes(file.toPath()).length);
    }

    private <T extends android.app.Activity> void assertExplains(Class<T> type) {
        File file = database(1000);
        ActivityController<T> controller = Robolectric.buildActivity(type).create();
        T activity = controller.get();
        Intent next = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(type.getSimpleName(), next);
        assertEquals(NewerDataActivity.class.getName(), next.getComponent().getClassName());
        assertTrue(activity.isFinishing());
        controller.destroy();
        assertUntouched(file);
        file.delete();
    }

    @Test public void everyScreenThatReadsTheDataExplainsInstead() {
        assertExplains(MainActivity.class);
        assertExplains(SettingsActivity.class);
        assertExplains(AddEditMemoryActivity.class);
        assertExplains(FindRepeatersActivity.class);
        assertExplains(ManageMemoriesActivity.class);
        assertExplains(ImportMemoriesActivity.class);
    }

    @Test public void theScreenSaysWhatHappenedAndWhatToDo() {
        NewerDataActivity activity = Robolectric.buildActivity(NewerDataActivity.class).create().get();
        String text = activity.<TextView>findViewById(R.id.newerDataText).getText().toString();
        assertEquals(activity.getString(R.string.newer_data_message), text);
        assertTrue(text.contains("newer version"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }

    @Test public void theServiceAndTheProblemReportLeaveNewerDataAlone() throws Exception {
        File file = database(1000);
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions("com.vagell.kv4pht.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
        ServiceController<RadioAudioService> service =
            Robolectric.buildService(RadioAudioService.class).create().startCommand(0, 0);
        Thread.sleep(700);
        ActivityController<ReportActivity> report =
            Robolectric.buildActivity(ReportActivity.class).create().start().resume().visible();
        for (int i = 0; i < 20; i++) {
            Thread.sleep(50);
            ShadowLooper.idleMainLooper();
        }
        assertTrue(report.get().findViewById(R.id.shareReportButton).isEnabled());
        assertTrue(Shadows.shadowOf(service.get()).isStoppedBySelf());
        service.destroy();
        assertUntouched(file);
    }
}
