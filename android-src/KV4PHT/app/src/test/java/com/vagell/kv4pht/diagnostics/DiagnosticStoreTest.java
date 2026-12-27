package com.vagell.kv4pht.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class DiagnosticStoreTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private DiagnosticStore store;
    private LocalDateTime now = LocalDateTime.of(2026, 1, 20, 12, 0);

    @Before public void setUp() throws IOException {
        store = new DiagnosticStore(folder.newFolder("diagnostics"), () -> now);
    }

    private File[] logs() {
        return new File(folder.getRoot(), "diagnostics/logs").listFiles();
    }

    @Test public void linesAreKeptInTheOrderTheyCame() {
        store.append("radio", "connected");
        now = now.plusDays(1);
        store.append("radio", "lost");

        String log = store.log(10_000);
        assertTrue(log.indexOf("connected") >= 0);
        assertTrue(log.indexOf("connected") < log.indexOf("lost"));
        assertTrue(log.startsWith("2026-01-20 12:00:00 radio: connected"));
    }

    @Test public void filesOlderThanAWeekGo() {
        store.append("app", "old");
        now = now.plusDays(8);
        store.append("app", "new");

        assertFalse(store.log(10_000).contains("old"));
        assertTrue(store.log(10_000).contains("new"));
    }

    @Test public void atMostEightFilesOfOneMegabyteStay() {
        String line = new String(new char[1000]).replace('\0', 'x');
        for (int i = 0; i < 9_000; i++) {
            store.append("app", line);
        }

        assertTrue(logs().length <= 8);
        for (File file : logs()) {
            assertTrue(file.length() <= 1_000_000);
        }
    }

    @Test public void theShownLogIsTheEndOfItAndStartsWithAWholeLine() {
        store.append("app", "first line");
        store.append("app", "second line");

        String log = store.log(50);
        assertFalse(log.contains("first"));
        assertTrue(log.startsWith("2026-01-20"));
        assertTrue(log.contains("second line"));
    }

    @Test public void pathsTokensAndAddressesNeverReachTheFile() {
        store.append("app", "open /data/user/0/x/files/a.db rbuapp_Abc123-_ passcode 12345 at AA:BB:CC:DD:EE:FF");

        String log = store.log(10_000);
        assertFalse(log.contains("/data"));
        assertFalse(log.contains("rbuapp_Abc"));
        assertFalse(log.contains("12345"));
        assertFalse(log.contains("AA:BB"));
    }

    @Test public void aCrashKeepsItsFramesButNotItsText() {
        store.saveCrash("app 1.0", new IllegalStateException("secret message text",
            new IOException("/home/someone/file")));

        String crashes = store.crashes();
        assertTrue(crashes.contains("java.lang.IllegalStateException"));
        assertTrue(crashes.contains("java.io.IOException"));
        assertTrue(crashes.contains("DiagnosticStoreTest"));
        assertFalse(crashes.contains("secret"));
        assertFalse(crashes.contains("someone"));
    }

    @Test public void aNewCrashIsAskedAboutOnce() {
        assertFalse(store.takeNewCrash());
        store.saveCrash("app 1.0", new RuntimeException());
        assertTrue(store.takeNewCrash());
        assertFalse(store.takeNewCrash());
    }

    @Test public void atMostFiveCrashesStay() {
        for (int i = 0; i < 7; i++) {
            store.saveCrash("crash number " + i, new RuntimeException());
            now = now.plusSeconds(1);
        }

        assertFalse(store.crashes().contains("number 1"));
        assertTrue(store.crashes().contains("number 2"));
    }

    @Test public void theLastFirmwareStaysAndDeletingTakesAll() {
        store.rememberFirmware("17, VHF");
        assertEquals("17, VHF", store.lastFirmware());
        store.append("app", "x");
        store.saveCrash("app", new RuntimeException());

        store.deleteAll();

        assertEquals("", store.log(1000));
        assertEquals("", store.crashes());
        assertFalse(store.takeNewCrash());
    }
}
