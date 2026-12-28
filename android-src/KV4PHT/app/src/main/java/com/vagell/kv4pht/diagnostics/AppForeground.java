package com.vagell.kv4pht.diagnostics;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Whether one of the screens of the app is visible. */
public final class AppForeground implements Application.ActivityLifecycleCallbacks {
    private static volatile int started;

    public static boolean isOnScreen() {
        return started > 0;
    }

    @Override public void onActivityStarted(Activity activity) {
        started++;
    }

    @Override public void onActivityStopped(Activity activity) {
        started = Math.max(0, started - 1);
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityResumed(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
