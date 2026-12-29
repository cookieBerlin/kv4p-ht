package com.vagell.kv4pht.diagnostics;

import android.app.Application;

import java.util.function.Consumer;

/** Starts the log and keeps a report of every crash (ADR-0059). */
public class DiagnosticsApplication extends Application {
    /** Saves the crash, then passes it on, even when saving fails. */
    static Thread.UncaughtExceptionHandler crashHandler(Consumer<Throwable> save,
            Thread.UncaughtExceptionHandler previous) {
        return (thread, error) -> {
            // Written on this thread: the process ends right after.
            try {
                save.accept(error);
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, error);
                }
            }
        };
    }

    @Override public void onCreate() {
        super.onCreate();
        DiagnosticLog.install(this);
        registerActivityLifecycleCallbacks(new AppForeground());
        Thread.setDefaultUncaughtExceptionHandler(
            crashHandler(DiagnosticLog::saveCrash, Thread.getDefaultUncaughtExceptionHandler()));
        DiagnosticLog.log("app", "start\n" + DiagnosticLog.system().trim());
    }
}
