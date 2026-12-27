package com.vagell.kv4pht.ui;

import android.app.Activity;
import android.content.Intent;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.diagnostics.DiagnosticLog;
import com.vagell.kv4pht.diagnostics.ReportActivity;

/** After a new crash, asks once whether to report it (ADR-0059). */
final class CrashQuestion {
    private CrashQuestion() {
    }

    static void askAfterCrash(Activity activity) {
        if (!DiagnosticLog.takeNewCrash()) {
            return;
        }
        new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.crash_title)
            .setMessage(R.string.crash_message)
            .setPositiveButton(R.string.crash_report, (dialog, which) ->
                activity.startActivity(new Intent(activity, ReportActivity.class)))
            .setNegativeButton(R.string.crash_not_now, null)
            .show();
    }
}
