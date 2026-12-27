package com.vagell.kv4pht.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.Switch;
import android.widget.TextView;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.snackbar.BaseTransientBottomBar;
import com.google.android.material.snackbar.Snackbar;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.AprsCallsigns;
import com.vagell.kv4pht.data.AprsFeedRow;
import com.vagell.kv4pht.data.AprsHistory;
import com.vagell.kv4pht.data.AprsListFilter;
import com.vagell.kv4pht.radio.RadioAudioService;
import io.github.dkaukov.aprs.AprsEvent;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** The tools of the APRS page: filter, export, history, distances and what a row offers. */
final class AprsPage implements APRSAdapter.Rows {
    static final int REQUEST_EXPORT = 21;
    /** The position of this device is asked for at most this often. */
    private static final long LOCATION_INTERVAL_MS = 60_000L;
    private static final String TAG = "AprsPage";

    /** In the order the filter offers them. */
    private static final int[][] TYPES = {
        {AprsEvent.MESSAGE_TYPE, R.string.aprs_type_messages},
        {AprsEvent.POSITION_TYPE, R.string.aprs_type_positions},
        {AprsEvent.OBJECT_TYPE, R.string.aprs_type_objects},
        {AprsEvent.WEATHER_TYPE, R.string.aprs_type_weather},
        {AprsEvent.STATUS_TYPE, R.string.aprs_type_status},
        {AprsEvent.STATION_CAPABILITIES_TYPE, R.string.aprs_type_capabilities},
        {AprsEvent.UNKNOWN_TYPE, R.string.aprs_type_other},
    };

    /** What the page needs from the main screen. */
    interface Host {
        RadioAudioService service();
        /** The callsign of the settings, empty while there is none. */
        String callsign();
        boolean canSend();
        /** Whether the APRS page is what the user sees. */
        boolean isOnScreen();
        /** Whether the main screen is in front, on whatever page. */
        boolean isAppInFront();
        void fillRecipient(String callsign);
        void requestLocation(Runnable granted);
        boolean listenOnly();
        boolean isRadioConnected();
        /** {@code done} learns on the main thread whether the message was taken. */
        void sendMessage(String to, String text, Consumer<Boolean> done);
        void sendMessageAgain(String to, String text, long replacedId);
        /** Whether the radio is the simulator now. */
        default boolean isSimulator() {
            return false;
        }
    }

    private final Activity activity;
    private final Host host;
    private final AppDatabase database;
    private final APRSAdapter adapter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private AprsListFilter filter = AprsListFilter.NONE;
    private AprsUnits units = AprsUnits.SYSTEM;
    private double[] position;
    private long positionAskedMs;
    private boolean locationRefused;
    private final AprsChatPage chats;

    AprsPage(Activity activity, Host host, AppDatabase database, APRSAdapter adapter) {
        this.activity = activity;
        this.host = host;
        this.database = database;
        this.adapter = adapter;
        adapter.setRows(this);
        chats = new AprsChatPage(activity, host, database, executor);
        activity.findViewById(R.id.aprsFilterButton).setOnClickListener(v -> showFilter());
        activity.findViewById(R.id.aprsClearFilter).setOnClickListener(v -> setFilter(AprsListFilter.NONE));
        activity.findViewById(R.id.aprsMoreButton).setOnClickListener(this::showMore);
        activity.findViewById(R.id.aprsLoadMore).setOnClickListener(v -> {
            if (host.service() != null) host.service().loadMoreAprsHistory();
        });
    }

    void close() {
        executor.shutdown();
    }

    void applySettings(Map<String, String> settings) {
        filter = AprsListFilter.decode(settings.get(AppSetting.SETTING_APRS_LIST_FILTER));
        units = AprsUnits.of(settings.get(AppSetting.SETTING_APRS_UNITS));
        adapter.setUnits(units);
        RadioAudioService service = host.service();
        if (service != null) {
            service.setAprsListFilter(filter);
            service.pruneAprsHistory();
        }
        showFilterNotice();
        chats.applySettings(settings);
    }

    /** When the page came on screen or left it, or something of the radio changed. */
    void refresh() {
        chats.render();
        refreshPosition();
    }

    void openChat(String peer) {
        chats.open(peer);
    }

    /** The packets of one station, found by its callsign, as the map asks for them. */
    void showPacketsOf(String callsign) {
        setFilter(new AprsListFilter(callsign, filter.types, filter.forMe));
        chats.showPackets();
    }

    AprsChatPage chats() {
        return chats;
    }

    /** After each change of the list. */
    void onFeed(List<AprsFeedRow> feed) {
        boolean empty = feed == null || feed.isEmpty();
        TextView emptyText = activity.findViewById(R.id.aprsEmpty);
        emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
        emptyText.setText(filter.isEmpty() ? R.string.aprs_empty : R.string.aprs_empty_filtered);
        activity.findViewById(R.id.aprsLoadMore).setVisibility(
            host.service() != null && host.service().hasMoreAprsHistory() ? View.VISIBLE : View.GONE);
        chats.reload();
        refreshPosition();
    }

    // Filter

    AprsListFilter filter() {
        return filter;
    }

    void setFilter(AprsListFilter value) {
        filter = value;
        executor.execute(() -> database.saveAppSetting(AppSetting.SETTING_APRS_LIST_FILTER, value.encode()));
        if (host.service() != null) host.service().setAprsListFilter(value);
        showFilterNotice();
    }

    static String summary(Activity activity, AprsListFilter filter) {
        StringBuilder summary = new StringBuilder(filter.term());
        if (filter.forMe) {
            append(summary, activity.getString(R.string.aprs_only_for_me));
        } else {
            for (int[] type : TYPES) {
                if (filter.types.contains(type[0])) append(summary, activity.getString(type[1]));
            }
        }
        return summary.toString();
    }

    private static void append(StringBuilder text, String part) {
        text.append(text.length() == 0 ? "" : ", ").append(part);
    }

    private void showFilterNotice() {
        activity.findViewById(R.id.aprsFilterNotice).setVisibility(filter.isEmpty() ? View.GONE : View.VISIBLE);
        activity.<TextView>findViewById(R.id.aprsFilterSummary)
            .setText(activity.getString(R.string.aprs_filter_summary, summary(activity, filter)));
    }

    BottomSheetDialog showFilter() {
        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        sheet.setContentView(R.layout.aprs_filter_sheet);
        EditText callsign = sheet.findViewById(R.id.aprsFilterCallsign);
        Switch forMe = sheet.findViewById(R.id.aprsFilterForMe);
        ViewGroup types = sheet.findViewById(R.id.aprsFilterTypes);
        callsign.setText(filter.callsign);
        forMe.setChecked(filter.forMe);
        forMe.setEnabled(!host.callsign().isEmpty() || filter.forMe);
        if (host.callsign().isEmpty()) {
            sheet.<TextView>findViewById(R.id.aprsFilterForMeHelp).setText(R.string.aprs_needs_callsign);
        }
        for (int[] type : TYPES) {
            CheckBox box = new CheckBox(sheet.getContext());
            box.setText(type[1]);
            box.setTextSize(18);
            box.setTextColor(activity.getColor(R.color.primary));
            box.setButtonTintList(activity.getColorStateList(R.color.primary));
            box.setMinHeight(Math.round(48 * activity.getResources().getDisplayMetrics().density));
            box.setTag(type[0]);
            box.setChecked(filter.types.contains(type[0]));
            box.setEnabled(!filter.forMe);
            box.setOnCheckedChangeListener((button, checked) -> {
                Set<Integer> chosen = new TreeSet<>(filter.types);
                if (checked) chosen.add(type[0]);
                else chosen.remove(type[0]);
                setFilter(new AprsListFilter(filter.callsign, chosen, filter.forMe));
            });
            types.addView(box);
        }
        forMe.setOnCheckedChangeListener((button, checked) -> {
            setFilter(new AprsListFilter(filter.callsign, filter.types, checked));
            for (int i = 0; i < types.getChildCount(); i++) types.getChildAt(i).setEnabled(!checked);
        });
        callsign.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) {
                setFilter(new AprsListFilter(text.toString(), filter.types, filter.forMe));
            }
        });
        sheet.findViewById(R.id.aprsFilterReset).setOnClickListener(v -> {
            setFilter(AprsListFilter.NONE);
            sheet.dismiss();
        });
        sheet.show();
        return sheet;
    }

    // Notifications

    void onRadioConnected() {
        chats.onRadioConnected();
    }

    void onNotificationsAnswered(int[] results) {
        chats.onNotificationsAnswered(results);
    }

    // Export

    private static final String STATE_FORMAT = "aprsExportFormat";
    private static final String STATE_FILTER = "aprsExportFilter";
    private static final String STATE_OWN = "aprsExportCallsign";

    /** What was chosen for the export; the system's screen may outlive this one. */
    private AprsExport exportFormat = AprsExport.CSV;
    private AprsListFilter exportFilter = AprsListFilter.NONE;
    private String exportOwn = "";

    void save(Bundle state) {
        state.putString(STATE_FORMAT, exportFormat.name());
        state.putString(STATE_FILTER, exportFilter.encode());
        state.putString(STATE_OWN, exportOwn);
    }

    void restore(Bundle state) {
        if (state == null || state.getString(STATE_FORMAT) == null) return;
        exportFormat = AprsExport.valueOf(state.getString(STATE_FORMAT));
        exportFilter = AprsListFilter.decode(state.getString(STATE_FILTER));
        exportOwn = state.getString(STATE_OWN, "");
    }

    AprsExport exportFormat() {
        return exportFormat;
    }

    AprsListFilter exportFilter() {
        return exportFilter;
    }

    private void showMore(View anchor) {
        PopupMenu menu = new PopupMenu(activity, anchor);
        addMoreActions(menu.getMenu());
        menu.show();
    }

    void addMoreActions(Menu menu) {
        menu.add(R.string.aprs_export_csv_action).setOnMenuItemClickListener(item -> {
            startExport(AprsExport.CSV);
            return true;
        });
        menu.add(R.string.aprs_export_raw_action).setOnMenuItemClickListener(item -> {
            startExport(AprsExport.RAW);
            return true;
        });
        if (offersDistances()) {
            menu.add(R.string.aprs_show_distances).setOnMenuItemClickListener(item -> {
                host.requestLocation(this::refreshPosition);
                locationRefused = true;
                return true;
            });
        }
    }

    /** Asks where to save, with the system's own screen. */
    void startExport(AprsExport format) {
        exportFormat = format;
        exportFilter = filter;
        exportOwn = host.callsign();
        activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(format.mimeType)
            .putExtra(Intent.EXTRA_TITLE, format.fileName), REQUEST_EXPORT);
    }

    void onExportChosen(int resultCode, Intent data) {
        Uri target = data == null ? null : data.getData();
        if (resultCode != Activity.RESULT_OK || target == null) return;
        AprsExport format = exportFormat;
        AprsListFilter chosen = exportFilter;
        String own = exportOwn;
        executor.execute(() -> {
            int message = R.string.aprs_exported;
            try (OutputStream out = activity.getContentResolver().openOutputStream(target, "wt")) {
                List<AprsHistory.Exported> events = new AprsHistory(database).export(chosen, own);
                out.write(format.text(events).getBytes(StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Export failed: " + e.getClass().getSimpleName());
                message = R.string.aprs_export_failed;
            }
            int shown = message;
            activity.runOnUiThread(() -> Snackbar.make(activity.findViewById(R.id.mainTopLevelLayout),
                shown, BaseTransientBottomBar.LENGTH_LONG).show());
        });
    }

    // Rows

    @Override public void onOpen(AprsEvent event) {
        String peer = chatPeer(event);
        if (peer == null) reply(event);
        else openChat(peer);
    }

    private String chatPeer(AprsEvent event) {
        return event.getType() != AprsEvent.MESSAGE_TYPE ? null
            : AprsCallsigns.chatPeer(event.getFromCallsign(), event.getToCallsign(), host.callsign());
    }

    @Override public void onMore(View anchor, AprsEvent event) {
        PopupMenu menu = new PopupMenu(activity, anchor);
        addRowActions(menu.getMenu(), event);
        menu.show();
    }

    void addRowActions(Menu menu, AprsEvent event) {
        if (canReply(event)) {
            menu.add(R.string.aprs_reply).setOnMenuItemClickListener(item -> {
                reply(event);
                return true;
            });
        }
        String peer = chatPeer(event);
        if (peer != null) {
            menu.add(R.string.aprs_open_chat).setOnMenuItemClickListener(item -> {
                openChat(peer);
                return true;
            });
        }
        menu.add(R.string.delete).setOnMenuItemClickListener(item -> {
            delete(event.getId());
            return true;
        });
    }

    private void delete(long id) {
        if (host.service() != null) host.service().deleteAprsEvents(Collections.singletonList(id));
    }

    private boolean canReply(AprsEvent event) {
        return event.getType() == AprsEvent.MESSAGE_TYPE && host.canSend();
    }

    /** Fills in the other station of a message as the recipient. */
    private void reply(AprsEvent event) {
        if (!canReply(event)) return;
        boolean own = isOwn(event);
        host.fillRecipient(own ? event.getToCallsign() : event.getFromCallsign());
    }

    private boolean isOwn(AprsEvent event) {
        return AprsCallsigns.clean(event.getFromCallsign()).equals(AprsCallsigns.clean(host.callsign()));
    }

    @Override public String distance(AprsEvent event) {
        if (position == null || isOwn(event)
                || (event.getPositionLat() == 0 && event.getPositionLong() == 0)) {
            return null;
        }
        String distance = units.distance(StationDistance.meters(position[0], position[1],
            event.getPositionLat(), event.getPositionLong()), locale());
        Integer direction = StationDistance.compassPoint(position[0], position[1],
            event.getPositionLat(), event.getPositionLong());
        return direction == null ? distance
            : distance + " " + activity.getResources().getStringArray(R.array.aprs_compass)[direction];
    }

    private Locale locale() {
        return activity.getResources().getConfiguration().getLocales().get(0);
    }

    // Distances

    private boolean mayLocate() {
        return activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
            || activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    /** The list does not ask for access when it opens; its menu does. After a refusal there is no hint. */
    private boolean offersDistances() {
        return !mayLocate() && !locationRefused
            && !activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    /** Read only while the list is on screen; it stays on the device. */
    void refreshPosition() {
        long now = SystemClock.elapsedRealtime();
        if (!host.isOnScreen() || !mayLocate()
                || (positionAskedMs != 0 && now - positionAskedMs < LOCATION_INTERVAL_MS)) {
            return;
        }
        positionAskedMs = now;
        try {
            LocationServices.getFusedLocationProviderClient(activity)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                .addOnSuccessListener(activity, location -> {
                    if (location != null) setPosition(location.getLatitude(), location.getLongitude());
                });
        } catch (SecurityException e) {
            Log.w(TAG, "No access to the location");
        }
    }

    void setPosition(double latitude, double longitude) {
        position = new double[] {latitude, longitude};
        adapter.notifyDataSetChanged();
    }
}
