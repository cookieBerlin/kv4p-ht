package com.vagell.kv4pht.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vagell.kv4pht.BuildConfig;
import com.vagell.kv4pht.R;

import java.util.List;

/** At the first start of a new version, offers its section of the changelog once (ADR-0069). */
final class WhatsNew {
    private WhatsNew() {
    }

    static void offerAfterUpdate(Activity activity) {
        SharedPreferences preferences = activity.getSharedPreferences("whatsNew", Context.MODE_PRIVATE);
        String seen = preferences.getString("version", null);
        preferences.edit().putString("version", BuildConfig.VERSION_NAME).apply();
        List<Changelog.Block> news = Changelog.offer(
            Changelog.parse(ChangelogActivity.read(activity)), BuildConfig.VERSION_NAME, seen);
        if (news.isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (Changelog.Block block : news) {
            text.append(block.kind == Changelog.Kind.ITEM ? "• " : "").append(block.text).append('\n');
        }
        new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.whats_new)
            .setMessage(text.toString().trim())
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.whats_new_all, (dialog, which) ->
                activity.startActivity(new Intent(activity, ChangelogActivity.class)))
            .show();
    }
}
