package com.vagell.kv4pht.diagnostics;

import android.app.Application;

/** Starts the log and keeps a report of every crash (ADR-0059). */
public class DiagnosticsApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        DiagnosticLog.install(this);
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            // Written on this thread: the process ends right after.
            DiagnosticLog.saveCrash(error);
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
        DiagnosticLog.log("app", "start\n" + DiagnosticLog.system().trim());
    }
}
