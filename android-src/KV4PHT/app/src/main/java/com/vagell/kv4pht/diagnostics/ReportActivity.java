package com.vagell.kv4pht.diagnostics;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.google.android.material.snackbar.Snackbar;
import com.vagell.kv4pht.BuildConfig;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * <i>Report a problem</i>: shows the whole report before the system's share sheet gets it, so that
 * nothing leaves the device unseen (ADR-0059).
 */
public class ReportActivity extends AppCompatActivity {
    /** As much of the log as is shown, and so shared. */
    private static final int LOG_CHARS = 60_000;
    private static final long SHARED_FILE_KEPT_MS = 3_600_000;
    private static final String FILE_NAME = "kv4p-problem-report.txt";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private String report = "";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_report);
        setTitle(R.string.report_problem);
        findViewById(R.id.shareReportButton).setOnClickListener(this::share);
        findViewById(R.id.deleteLogButton).setOnClickListener(this::delete);
        findViewById(R.id.openIssueButton).setOnClickListener(this::openIssue);
        if (BuildConfig.REPOSITORY_URL.isEmpty()) {
            findViewById(R.id.openIssueButton).setVisibility(View.GONE);
        }
        // Not one just shared: the app that got it may still be reading it, also after a rotation.
        if (System.currentTimeMillis() - sharedFile().lastModified() > SHARED_FILE_KEPT_MS) {
            deleteSharedFile();
        }
        load();
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private void load() {
        findViewById(R.id.shareReportButton).setEnabled(false);
        worker.execute(() -> {
            String text = build();
            runOnUiThread(() -> show(text));
        });
    }

    private String build() {
        DiagnosticStore store = DiagnosticLog.store();
        return ProblemReport.text(DiagnosticLog.system(), store.lastFirmware(), store.crashes(),
            store.log(LOG_CHARS), callsign());
    }

    /** To take it out of the report. Data of a newer version of the app is only read. */
    private String callsign() {
        if (AppDatabase.isFromNewerVersion(this)) {
            return AppDatabase.readSetting(this, AppSetting.SETTING_CALLSIGN);
        }
        AppSetting callsign = AppDatabase.getInstance(getApplicationContext()).appSettingDao()
            .getByName(AppSetting.SETTING_CALLSIGN);
        return callsign == null || callsign.value == null ? "" : callsign.value;
    }

    void show(String text) {
        report = text;
        this.<TextView>findViewById(R.id.reportText).setText(text);
        findViewById(R.id.shareReportButton).setEnabled(true);
    }

    private void share(View view) {
        try {
            File file = sharedFile();
            Files.createDirectories(file.getParentFile().toPath());
            Files.write(file.toPath(), report.getBytes(StandardCharsets.UTF_8));
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".reports", file);
            Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, FILE_NAME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri(FILE_NAME, uri));
            startActivity(Intent.createChooser(send, getString(R.string.share_report)));
        } catch (IOException e) {
            DiagnosticLog.error("app", "could not write the report", e);
            Snackbar.make(view, R.string.report_failed, Snackbar.LENGTH_LONG).show();
        }
    }

    private File sharedFile() {
        return new File(new File(getCacheDir(), "reports"), FILE_NAME);
    }

    /** A file that does not exist counts as old, and there is nothing to delete. */
    private void deleteSharedFile() {
        File file = sharedFile();
        if (file.exists() && !file.delete()) {
            DiagnosticLog.log("app", "could not delete the shared report");
        }
    }

    /** Opens the prepared issue in the browser; nothing is sent before the user submits it. */
    private void openIssue(View view) {
        String url = ProblemReport.issueUrl(BuildConfig.REPOSITORY_URL, DiagnosticLog.system(),
            DiagnosticLog.store().lastFirmware());
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Snackbar.make(view, R.string.no_browser, Snackbar.LENGTH_LONG).show();
        }
    }

    private void delete(View view) { // NOSONAR S1172: click listener signature.
        worker.execute(() -> {
            DiagnosticLog.store().deleteAll();
            deleteSharedFile();
            runOnUiThread(() -> {
                if (!isDestroyed()) load();
            });
        });
    }
}
