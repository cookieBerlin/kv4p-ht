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
        assertTrue(log.startsWith("2026-01-20 12:00:00.000 I radio: connected"));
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

    @Test public void linesCarryTheirLevel() {
        store.append(LogLevel.ERROR, "radio", "broke");

        assertTrue(store.log(1000).startsWith("2026-01-20 12:00:00.000 E radio: broke"));
    }

    @Test public void detailedLoggingIsOffAndEndsByItselfAfterADay() {
        store.append(LogLevel.DETAIL, "radio", "quiet");
        assertFalse(store.log(1000).contains("quiet"));

        store.setDetailed(true);
        now = now.plusHours(23);
        store.append(LogLevel.DETAIL, "radio", "loud");
        assertTrue(store.isDetailed());
        now = now.plusHours(2);
        store.append(LogLevel.DETAIL, "radio", "over");

        assertFalse(store.isDetailed());
        assertTrue(store.log(1000).contains("loud"));
        assertFalse(store.log(1000).contains("over"));
    }

    @Test public void aListenerGetsWhatIsWritten() {
        java.util.List<String> heard = new java.util.ArrayList<>();
        java.util.function.Consumer<String> listener = heard::add;
        store.addListener(listener);
        store.append("app", "one");
        store.removeListener(listener);
        store.append("app", "two");

        assertEquals(1, heard.size());
        assertTrue(heard.get(0).endsWith("app: one"));
    }

    @Test public void theSizeIsThatOfTheFiles() {
        assertEquals(0, store.size());
        store.append("app", "one");
        assertTrue(store.size() > 0);
    }

    @Test public void detailedLinesNeverPushOutTheRest() {
        store.setDetailed(true);
        store.append("tx", "the event that matters");
        String packet = new String(new char[1000]).replace('\0', 'p');
        for (int i = 0; i < 9_000; i++) {
            store.append(LogLevel.DETAIL, "packet", packet);
        }

        assertTrue(store.size() <= 4_000_000);
        assertTrue(store.log(60_000).contains("the event that matters"));
        assertTrue(store.log(60_000).contains("packet: ppp"));
    }

    @Test public void detailedAndOtherLinesComeInTheOrderTheyWereWritten() {
        store.setDetailed(true);
        store.append("app", "one");
        now = now.plusNanos(1_000_000);
        store.append(LogLevel.DETAIL, "packet", "two");
        now = now.plusNanos(1_000_000);
        store.append("app", "three");

        String log = store.log(10_000);
        assertTrue(log.indexOf("one") < log.indexOf("two"));
        assertTrue(log.indexOf("two") < log.indexOf("three"));
    }

    @Test public void askingWhetherDetailIsOnNeverWaitsForAWrite() throws Exception {
        java.util.concurrent.CountDownLatch answered = new java.util.concurrent.CountDownLatch(1);
        synchronized (store) {
            new Thread(() -> {
                store.isDetailed();
                answered.countDown();
            }).start();
            assertTrue(answered.await(2, java.util.concurrent.TimeUnit.SECONDS));
        }
    }
}
