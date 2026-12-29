package com.vagell.kv4pht.ui;

import android.content.Context;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;

import com.vagell.kv4pht.R;
import com.vagell.kv4pht.diagnostics.DiagnosticLog;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/** <i>What's new</i>: the whole changelog that came with this build. */
public class ChangelogActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_changelog);
        setTitle(R.string.whats_new);
        LinearLayout list = findViewById(R.id.changelogList);
        for (Changelog.Block block : Changelog.parse(read(this))) {
            list.addView(view(block));
        }
    }

    private TextView view(Changelog.Block block) {
        TextView view = new TextView(this);
        view.setTextColor(getColor(R.color.primary));
        float size = 16;
        if (block.kind == Changelog.Kind.SECTION) {
            size = 22;
        } else if (block.kind == Changelog.Kind.GROUP) {
            size = 18;
        }
        view.setTextSize(size);
        boolean heading = block.kind == Changelog.Kind.SECTION || block.kind == Changelog.Kind.GROUP;
        ViewCompat.setAccessibilityHeading(view, heading);
        view.setPadding(0, (int) ((heading ? 16 : 4) * getResources().getDisplayMetrics().density), 0, 0);
        view.setText(block.kind == Changelog.Kind.ITEM ? "• " + block.text : block.text);
        return view;
    }

    static String read(Context context) {
        try (InputStream in = context.getAssets().open("CHANGELOG.md");
             Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name())) {
            return scanner.useDelimiter("\\A").hasNext() ? scanner.next() : "";
        } catch (IOException e) {
            DiagnosticLog.error("app", "changelog missing", e);
            return "";
        }
    }
}
