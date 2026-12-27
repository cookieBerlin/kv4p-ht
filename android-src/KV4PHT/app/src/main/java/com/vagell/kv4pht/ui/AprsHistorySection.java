package com.vagell.kv4pht.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Switch;
import android.widget.TextView;
import androidx.core.app.NotificationManagerCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.AprsHistory;
import com.vagell.kv4pht.data.AprsHistorySettings;
import com.vagell.kv4pht.radio.RadioAudioService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Units and history of APRS in the settings (ADR-0055, ADR-0057). */
final class AprsHistorySection {
    private static final int[] PACKET_DAYS = {1, 7, 30, 0};
    private static final int[] PACKET_LABELS = {
        R.string.aprs_days_1, R.string.aprs_days_7, R.string.aprs_days_30, R.string.aprs_days_unlimited};
    private static final int[] MESSAGE_DAYS = {30, 90, 365, 0};
    private static final int[] MESSAGE_LABELS = {
        R.string.aprs_days_30, R.string.aprs_days_90, R.string.aprs_days_365, R.string.aprs_days_unlimited};
    private static final int[] UNIT_LABELS = {
        R.string.aprs_units_system, R.string.aprs_units_metric, R.string.aprs_units_imperial};

    private final Activity activity;
    private final AppDatabase database;
    private final Supplier<RadioAudioService> service;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** While the stored values are shown, a change is not one of the user. */
    private boolean showing;

    AprsHistorySection(Activity activity, AppDatabase database, Supplier<RadioAudioService> service) {
        this.activity = activity;
        this.database = database;
        this.service = service;
        dropdown(R.id.aprsUnitsTextView, UNIT_LABELS, position ->
            save(AppSetting.SETTING_APRS_UNITS, AprsUnits.values()[position].key()));
        dropdown(R.id.aprsKeepDaysTextView, PACKET_LABELS, position ->
            save(AppSetting.SETTING_APRS_KEEP_DAYS, Integer.toString(PACKET_DAYS[position])));
        dropdown(R.id.aprsKeepMessagesTextView, MESSAGE_LABELS, position ->
            save(AppSetting.SETTING_APRS_KEEP_MESSAGES_DAYS, Integer.toString(MESSAGE_DAYS[position])));
        toggle(R.id.aprsKeepPacketsSwitch).setOnCheckedChangeListener((button, checked) -> {
            if (showing) return;
            save(AppSetting.SETTING_APRS_KEEP_PACKETS, Boolean.toString(checked));
            if (!checked) askToDeleteStored();
        });
        toggle(R.id.aprsKeepInternetSwitch).setOnCheckedChangeListener((button, checked) -> {
            if (!showing) save(AppSetting.SETTING_APRS_KEEP_INTERNET, Boolean.toString(checked));
        });
        toggle(R.id.aprsNotifySwitch).setOnCheckedChangeListener((button, checked) -> {
            if (showing) return;
            save(AppSetting.SETTING_APRS_NOTIFY, Boolean.toString(checked));
            if (checked) askForNotifications();
            showNotificationState();
        });
        activity.findViewById(R.id.aprsNotifySystemSettings).setOnClickListener(v -> activity.startActivity(
            new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName())));
        activity.findViewById(R.id.aprsDeleteAll).setOnClickListener(v -> new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.aprs_delete_all_title)
            .setMessage(R.string.aprs_delete_all_message)
            .setNegativeButton(R.string.cancel_display, null)
            .setPositiveButton(R.string.delete, (dialog, which) -> deleteAll())
            .show());
    }

    void close() {
        executor.shutdown();
    }

    private Switch toggle(int id) {
        return activity.findViewById(id);
    }

    private interface Chosen {
        void at(int position);
    }

    private void dropdown(int id, int[] labels, Chosen chosen) {
        AutoCompleteTextView view = activity.findViewById(id);
        List<String> options = new ArrayList<>();
        for (int label : labels) options.add(activity.getString(label));
        view.setAdapter(new ArrayAdapter<>(activity, R.layout.dropdown_item, options));
        view.setOnItemClickListener((parent, item, position, rowId) -> chosen.at(position));
    }

    private void choose(int id, int label) {
        activity.<AutoCompleteTextView>findViewById(id).setText(activity.getString(label), false);
    }

    private static int labelOf(int days, int[] choices, int[] labels) {
        for (int i = 0; i < choices.length; i++) {
            if (choices[i] == days) return labels[i];
        }
        return labels[labels.length - 1];
    }

    void show(Map<String, String> settings) {
        showing = true;
        AprsHistorySettings history = AprsHistorySettings.of(settings);
        choose(R.id.aprsUnitsTextView,
            UNIT_LABELS[AprsUnits.of(settings.get(AppSetting.SETTING_APRS_UNITS)).ordinal()]);
        choose(R.id.aprsKeepDaysTextView, labelOf(history.packetDays, PACKET_DAYS, PACKET_LABELS));
        choose(R.id.aprsKeepMessagesTextView, labelOf(history.messageDays, MESSAGE_DAYS, MESSAGE_LABELS));
        toggle(R.id.aprsKeepPacketsSwitch).setChecked(history.keepPackets);
        toggle(R.id.aprsKeepInternetSwitch).setChecked(history.keepInternetPackets);
        toggle(R.id.aprsNotifySwitch).setChecked(
            !Boolean.toString(false).equals(settings.get(AppSetting.SETTING_APRS_NOTIFY)));
        showing = false;
        showNotificationState();
        showCount();
    }

    private void askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activity.checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            save(AppSetting.SETTING_APRS_NOTIFY_ASKED, Boolean.toString(true));
            activity.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS},
                AprsChatPage.REQUEST_NOTIFICATIONS);
        }
    }

    /** Says so when notifications are wanted but the system does not show them. */
    void showNotificationState() {
        boolean blocked = toggle(R.id.aprsNotifySwitch).isChecked()
            && !NotificationManagerCompat.from(activity).areNotificationsEnabled();
        activity.findViewById(R.id.aprsNotifyBlocked).setVisibility(blocked ? View.VISIBLE : View.GONE);
        activity.findViewById(R.id.aprsNotifySystemSettings).setVisibility(blocked ? View.VISIBLE : View.GONE);
    }

    private void save(String key, String value) {
        executor.execute(() -> database.saveAppSetting(key, value));
    }

    private void showCount() {
        executor.execute(() -> {
            int count = new AprsHistory(database).storedCount();
            activity.runOnUiThread(() -> activity.<TextView>findViewById(R.id.aprsStoredCount)
                .setText(activity.getString(R.string.aprs_stored_count, count)));
        });
    }

    private void askToDeleteStored() {
        new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.aprs_delete_stored_title)
            .setMessage(R.string.aprs_delete_stored_message)
            .setNegativeButton(R.string.aprs_keep_stored, null)
            .setPositiveButton(R.string.delete, (dialog, which) -> deleteAll())
            .show();
    }

    private void deleteAll() {
        RadioAudioService running = service.get();
        if (running != null) {
            running.deleteAllAprsEvents();
        }
        executor.execute(() -> {
            if (running == null) new AprsHistory(database).deleteAll();
        });
        if (running == null) showCount();
        else activity.<TextView>findViewById(R.id.aprsStoredCount)
            .setText(activity.getString(R.string.aprs_stored_count, 0));
    }
}
