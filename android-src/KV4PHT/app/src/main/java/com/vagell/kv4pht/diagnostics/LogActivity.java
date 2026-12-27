package com.vagell.kv4pht.diagnostics;

import android.content.Intent;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.vagell.kv4pht.R;

/** The settings page <i>Logging</i> (ADR-0059). */
public class LogActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log);
        setTitle(R.string.logging);
        MaterialSwitch detailed = findViewById(R.id.detailedLoggingSwitch);
        detailed.setChecked(DiagnosticLog.store().isDetailed());
        detailed.setOnCheckedChangeListener((button, on) -> {
            DiagnosticLog.store().setDetailed(on);
            DiagnosticLog.log("app", "detailed logging " + (on ? "on" : "off"));
        });
        findViewById(R.id.liveViewButton).setOnClickListener(v -> open(LogViewActivity.class));
        findViewById(R.id.reportButton).setOnClickListener(v -> open(ReportActivity.class));
        findViewById(R.id.clearLogButton).setOnClickListener(this::clear);
    }

    @Override protected void onResume() {
        super.onResume();
        showSize();
    }

    private void open(Class<?> page) {
        startActivity(new Intent(this, page));
    }

    private void clear(View view) { // NOSONAR S1172: click listener signature.
        DiagnosticLog.store().deleteAll();
        showSize();
    }

    private void showSize() {
        this.<TextView>findViewById(R.id.logSize).setText(getString(R.string.log_size,
            Formatter.formatShortFileSize(this, DiagnosticLog.store().size())));
    }
}
