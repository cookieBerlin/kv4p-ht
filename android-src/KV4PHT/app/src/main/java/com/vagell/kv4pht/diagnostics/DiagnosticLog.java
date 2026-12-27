package com.vagell.kv4pht.diagnostics;

import android.content.Context;
import android.os.Build;

import com.vagell.kv4pht.BuildConfig;

import java.io.File;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Where the app writes what happens, for a problem report (ADR-0059). Callers give no callsigns,
 * message texts, positions, names of memories or radios. Without {@link #install} it does nothing.
 */
public final class DiagnosticLog {
    private static volatile DiagnosticStore store;
    private static ExecutorService writer;

    private DiagnosticLog() {
    }

    static synchronized void install(Context context) {
        // Not backed up: the no-backup directory never leaves the device.
        store = new DiagnosticStore(new File(context.getNoBackupFilesDir(), "diagnostics"),
            LocalDateTime::now);
        if (writer == null) {
            writer = Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "Diagnostics");
                thread.setDaemon(true);
                return thread;
            });
        }
    }

    /** Version of the app and the system, without anything that names the user. */
    static String system() {
        return "App: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n"
            + "System: Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
            + "Device: " + Build.MANUFACTURER + " " + Build.MODEL + "\n";
    }

    public static void log(String category, String message) {
        write(target -> target.append(LogLevel.INFO, category, message));
    }

    /** Something was refused or did not work, and the app goes on. */
    public static void warn(String category, String message) {
        write(target -> target.append(LogLevel.WARNING, category, message));
    }

    public static void fail(String category, String message) {
        write(target -> target.append(LogLevel.ERROR, category, message));
    }

    /** Written only with detailed logging. */
    public static void detail(String category, String message) {
        DiagnosticStore target = store;
        if (target != null && target.isDetailed()) {
            write(current -> current.append(LogLevel.DETAIL, category, message));
        }
    }

    /** An error by its class only; its text can hold a path or what was typed. */
    public static void error(String category, String message, Throwable error) {
        fail(category, message + " (" + error.getClass().getSimpleName() + ")");
    }

    public static void rememberFirmware(String description) {
        write(target -> target.rememberFirmware(description));
    }

    /** Whether the app crashed since this was last asked. */
    public static boolean takeNewCrash() {
        DiagnosticStore target = store;
        return target != null && target.takeNewCrash();
    }

    static DiagnosticStore store() {
        flush();
        return store;
    }

    static void saveCrash(Throwable error) {
        DiagnosticStore target = store;
        if (target != null) {
            target.saveCrash("app " + BuildConfig.VERSION_NAME + ", Android API " + Build.VERSION.SDK_INT,
                error);
        }
    }

    private static void write(Consumer<DiagnosticStore> change) {
        DiagnosticStore target = store;
        if (target != null) {
            writer.execute(() -> change.accept(target));
        }
    }

    private static void flush() {
        if (writer == null) {
            return;
        }
        try {
            writer.submit(() -> { }).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }
}
