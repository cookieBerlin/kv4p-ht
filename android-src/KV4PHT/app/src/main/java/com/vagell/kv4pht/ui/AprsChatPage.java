package com.vagell.kv4pht.ui;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.AprsCallsigns;
import com.vagell.kv4pht.data.AprsChats;
import com.vagell.kv4pht.data.AprsHistory;
import com.vagell.kv4pht.data.AprsHistorySettings;
import com.vagell.kv4pht.radio.MessageNotifier;
import io.github.dkaukov.aprs.AprsEvent;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/** The chats of the APRS page (ADR-0061). Sending goes through the service and so through its gate. */
final class AprsChatPage {
    static final int REQUEST_NOTIFICATIONS = 22;

    private final Activity activity;
    private final AprsPage.Host host;
    private final AppDatabase database;
    private final ExecutorService executor;
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            open(null);
        }
    };
    private final Map<String, String> drafts = new HashMap<>();
    private final Map<String, Long> readUntil = new HashMap<>();
    private final ChatsAdapter chatsAdapter = new ChatsAdapter();
    private final MessagesAdapter messagesAdapter = new MessagesAdapter();
    private List<AprsEvent> events = Collections.emptyList();
    private Set<Long> resent = Collections.emptySet();
    private Set<Long> simulated = Collections.emptySet();
    private List<AprsChats.Chat> chats = Collections.emptyList();
    private long baseline;
    private String peer;
    private String scrolledFor;
    private boolean showChats;
    private boolean keepPackets = true;
    private boolean retryMessages = true;
    private boolean notify = true;
    private boolean notifyAsked;
    private boolean settingsKnown;
    /** A radio has connected and the question about notifications has not been put yet. */
    private boolean connectionPending;
    private boolean sending;

    AprsChatPage(Activity activity, AprsPage.Host host, AppDatabase database, ExecutorService executor) {
        this.activity = activity;
        this.host = host;
        this.database = database;
        this.executor = executor;
        if (activity instanceof ComponentActivity) {
            ((ComponentActivity) activity).getOnBackPressedDispatcher().addCallback(back);
        }
        activity.<MaterialButtonToggleGroup>findViewById(R.id.aprsModeToggle)
            .check(R.id.aprsModePackets);
        activity.findViewById(R.id.aprsModePackets).setOnClickListener(v -> choose(false));
        activity.findViewById(R.id.aprsModeChats).setOnClickListener(v -> choose(true));
        RecyclerView list = activity.findViewById(R.id.aprsChatList);
        list.setLayoutManager(new LinearLayoutManager(activity));
        list.setAdapter(chatsAdapter);
        RecyclerView messages = activity.findViewById(R.id.aprsChatMessages);
        LinearLayoutManager fromEnd = new LinearLayoutManager(activity);
        fromEnd.setStackFromEnd(true);
        messages.setLayoutManager(fromEnd);
        messages.setAdapter(messagesAdapter);
        activity.findViewById(R.id.aprsNewChat).setOnClickListener(v -> askForNewChat());
        activity.findViewById(R.id.aprsChatBack).setOnClickListener(v -> open(null));
        activity.findViewById(R.id.aprsChatDelete).setOnClickListener(v -> askToDeleteChat());
        activity.findViewById(R.id.aprsChatSend).setOnClickListener(v -> send());
        input().addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) {
                if (peer != null) drafts.put(peer, text.toString());
                showCounter();
            }
        });
    }

    private EditText input() {
        return activity.findViewById(R.id.aprsChatInput);
    }

    void applySettings(Map<String, String> settings) {
        AprsHistorySettings history = AprsHistorySettings.of(settings);
        keepPackets = history.keepPackets;
        retryMessages = !Boolean.toString(false).equals(settings.get(AppSetting.SETTING_APRS_RETRY_MESSAGES));
        notify = !Boolean.toString(false).equals(settings.get(AppSetting.SETTING_APRS_NOTIFY));
        // Never back to false: the answer may still be on its way into the settings.
        notifyAsked |= Boolean.parseBoolean(settings.get(AppSetting.SETTING_APRS_NOTIFY_ASKED));
        showChats = Boolean.parseBoolean(settings.get(AppSetting.SETTING_APRS_SHOW_CHATS));
        for (Map.Entry<String, String> setting : settings.entrySet()) {
            if (setting.getKey().startsWith(AppSetting.SETTING_APRS_CHAT_READ_PREFIX)) {
                readUntil.merge(setting.getKey().substring(AppSetting.SETTING_APRS_CHAT_READ_PREFIX.length()),
                    parse(setting.getValue()), Math::max);
            }
        }
        String since = settings.get(AppSetting.SETTING_APRS_CHATS_SINCE);
        if (since == null && baseline == 0) {
            baseline = System.currentTimeMillis();
            save(AppSetting.SETTING_APRS_CHATS_SINCE, Long.toString(baseline));
        } else if (since != null) {
            baseline = parse(since);
        }
        settingsKnown = true;
        render();
        reload();
    }

    private static long parse(String value) {
        try {
            return value == null ? 0 : Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void save(String key, String value) {
        executor.execute(() -> database.saveAppSetting(key, value));
    }

    /** Reads the messages again, after anything of them changed. */
    void reload() {
        String own = host.callsign();
        executor.execute(() -> {
            AprsHistory history = new AprsHistory(database);
            List<AprsEvent> messages = history.messages(own);
            Set<Long> sentAgain = history.resentIds();
            Set<Long> madeUp = history.simulatedIds();
            activity.runOnUiThread(() -> {
                simulated = madeUp;
                show(messages, sentAgain);
            });
        });
    }

    /** A failed message is sent again only the way it was sent: on air, or in the simulator. */
    static boolean sameKindOfRadio(boolean simulatedMessage, boolean simulator) {
        return simulatedMessage == simulator;
    }

    void show(List<AprsEvent> messages, Set<Long> sentAgain) {
        events = messages;
        resent = sentAgain;
        render();
    }

    void showPackets() {
        activity.<MaterialButtonToggleGroup>findViewById(R.id.aprsModeToggle).check(R.id.aprsModePackets);
        choose(false);
    }

    private void choose(boolean chosen) {
        showChats = chosen;
        save(AppSetting.SETTING_APRS_SHOW_CHATS, Boolean.toString(chosen));
        if (chosen && notify) askForNotificationsOnce();
        render();
    }

    /** Also for the notification of the service, so whether messages are announced does not matter. */
    void onRadioConnected() {
        connectionPending = true;
    }

    private void askAfterConnecting() {
        // Only once it is known whether it was asked before, and while the question can be seen.
        if (!connectionPending || !settingsKnown || !host.isAppInFront()) return;
        connectionPending = false;
        askForNotificationsOnce();
    }

    private void askForNotificationsOnce() {
        if (notifyAsked || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        notifyAsked = true;
        activity.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
    }

    /** No results: the question was cut off by another one and is put again another time. */
    void onNotificationsAnswered(int[] results) {
        if (results.length == 0) {
            notifyAsked = false;
        } else {
            save(AppSetting.SETTING_APRS_NOTIFY_ASKED, Boolean.toString(true));
        }
    }

    /** Shows the chat with a station, or the list of chats. */
    void open(String chosen) {
        peer = chosen == null ? null : AprsCallsigns.clean(chosen);
        if (peer != null) {
            showChats = true;
            save(AppSetting.SETTING_APRS_SHOW_CHATS, Boolean.toString(true));
            input().setFilters(new InputFilter[] {new InputFilter.LengthFilter(AprsChats.textLimit(peer))});
            input().setText(drafts.get(peer));
        }
        render();
    }

    private boolean connected() {
        return host.isRadioConnected();
    }

    private AprsChats.Chat openChat() {
        for (AprsChats.Chat chat : chats) {
            if (chat.peer.equals(peer)) return chat;
        }
        return null;
    }

    void render() {
        askAfterConnecting();
        chats = AprsChats.of(events, resent, host.callsign(), readUntil, baseline);
        markRead();
        MaterialButtonToggleGroup toggle = activity.findViewById(R.id.aprsModeToggle);
        toggle.check(showChats ? R.id.aprsModeChats : R.id.aprsModePackets);
        boolean conversation = showChats && peer != null;
        visible(R.id.aprsTopRow, !conversation);
        visible(R.id.aprsPacketTools, !showChats);
        visible(R.id.aprsPacketsPane, !showChats);
        visible(R.id.aprsChatsPane, showChats);
        visible(R.id.aprsChatListPane, !conversation);
        visible(R.id.aprsConversation, conversation);
        back.setEnabled(conversation && host.isOnScreen());

        visible(R.id.aprsNewChat, host.canSend() && !AprsCallsigns.clean(host.callsign()).isEmpty());
        visible(R.id.aprsChatsNote, !keepPackets);
        visible(R.id.aprsChatsEmpty, chats.isEmpty());
        chatsAdapter.notifyDataSetChanged();
        if (conversation) renderConversation();
        showUnread();
    }

    private void visible(int id, boolean visible) {
        activity.findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void renderConversation() {
        activity.<TextView>findViewById(R.id.aprsChatTitle).setText(peer);
        AprsChats.Chat chat = openChat();
        messagesAdapter.messages = chat == null ? Collections.emptyList() : chat.messages;
        messagesAdapter.notifyDataSetChanged();
        // Only for another chat or another message: whoever reads older ones stays there.
        String shown = peer + " " + messagesAdapter.getItemCount();
        if (messagesAdapter.getItemCount() > 0 && !shown.equals(scrolledFor)) {
            scrolledFor = shown;
            activity.<RecyclerView>findViewById(R.id.aprsChatMessages)
                .scrollToPosition(messagesAdapter.getItemCount() - 1);
        }
        String blocked = null;
        if (!host.canSend()) {
            blocked = activity.getString(host.listenOnly()
                ? R.string.aprs_listen_only_note : R.string.no_transmit_no_callsign);
        } else if (!connected()) {
            blocked = activity.getString(R.string.aprs_chat_not_connected);
        }
        TextView note = activity.findViewById(R.id.aprsChatBlocked);
        note.setText(blocked);
        note.setVisibility(blocked == null ? View.GONE : View.VISIBLE);
        visible(R.id.aprsChatInputRow, blocked == null);
        visible(R.id.aprsChatNoMessages, messagesAdapter.getItemCount() == 0);
        showCounter();
    }

    private void showCounter() {
        if (peer == null) return;
        activity.<TextView>findViewById(R.id.aprsChatCounter)
            .setText(input().length() + "/" + AprsChats.textLimit(peer));
    }

    /** A chat is read only while it is on screen. */
    private void markRead() {
        if (!showChats || peer == null || !host.isOnScreen()) return;
        MessageNotifier.cancel(activity, peer);
        for (AprsChats.Chat chat : chats) {
            if (chat.peer.equals(peer) && chat.unread > 0) {
                long newest = chat.last().getFirstSeenMs();
                readUntil.put(peer, newest);
                save(AppSetting.SETTING_APRS_CHAT_READ_PREFIX + peer, Long.toString(newest));
                chat.unread = 0;
            }
        }
    }

    private void showUnread() {
        int unread = AprsChats.unread(chats);
        activity.<Button>findViewById(R.id.aprsModeChats).setText(unread == 0
            ? activity.getString(R.string.aprs_chats)
            : activity.getString(R.string.aprs_chats_count, unread));
        BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigationView);
        if (unread == 0) {
            navigation.removeBadge(R.id.text_chat_mode);
        } else {
            BadgeDrawable badge = navigation.getOrCreateBadge(R.id.text_chat_mode);
            badge.setNumber(unread);
        }
    }

    private void send() {
        String text = input().getText().toString().trim();
        if (peer == null || text.isEmpty() || !host.canSend() || !connected()) {
            render();
            return;
        }
        if (sending) return;
        sending = true;
        String to = peer;
        host.sendMessage(to, text, taken -> {
            sending = false;
            // What was refused stays to be sent later, and so does what was typed meanwhile.
            if (!taken || !text.equals(String.valueOf(drafts.get(to)).trim())) return;
            drafts.remove(to);
            if (to.equals(peer)) input().setText("");
        });
    }

    AlertDialog askForNewChat() {
        EditText callsign = new EditText(activity);
        callsign.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        callsign.setHint(R.string.aprs_filter_callsign);
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.aprs_new_chat)
            .setView(callsign)
            .setNegativeButton(R.string.cancel_display, null)
            .setPositiveButton(R.string.aprs_start_chat, null)
            .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String chosen = callsign.getText().toString();
            if (AprsChats.isCallsign(chosen)) {
                dialog.dismiss();
                open(chosen);
            } else {
                callsign.setError(activity.getString(R.string.aprs_new_chat_invalid));
            }
        });
        return dialog;
    }

    private void askToDeleteChat() {
        String chosen = peer;
        new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.aprs_delete_chat_title)
            .setMessage(R.string.aprs_delete_chat_message)
            .setNegativeButton(R.string.cancel_display, null)
            .setPositiveButton(R.string.delete, (dialog, which) -> {
                delete(AprsChats.ids(events, host.callsign(), chosen));
                drafts.remove(chosen);
                open(null);
            })
            .show();
    }

    private void delete(List<Long> ids) {
        if (host.service() != null) host.service().deleteAprsEvents(ids);
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        Holder(View view) {
            super(view);
        }
    }

    private View inflate(int layout, ViewGroup parent) {
        return LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
    }

    private String time(AprsEvent event) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(new Date(event.getFirstSeenMs()));
    }

    private final class ChatsAdapter extends RecyclerView.Adapter<Holder> {
        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(inflate(R.layout.aprs_chat_row, parent));
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            AprsChats.Chat chat = chats.get(position);
            View row = holder.itemView;
            row.<TextView>findViewById(R.id.aprsChatRowPeer).setText(chat.peer);
            TextView unread = row.findViewById(R.id.aprsChatRowUnread);
            unread.setVisibility(chat.unread > 0 ? View.VISIBLE : View.GONE);
            unread.setText(activity.getString(R.string.aprs_unread, chat.unread));
            row.<TextView>findViewById(R.id.aprsChatRowText).setText(chat.last().getBody());
            row.setOnClickListener(v -> open(chat.peer));
        }

        @Override public int getItemCount() {
            return chats.size();
        }
    }

    private final class MessagesAdapter extends RecyclerView.Adapter<Holder> {
        List<AprsEvent> messages = new ArrayList<>();

        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(inflate(R.layout.aprs_chat_bubble, parent));
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            AprsEvent event = messages.get(position);
            View row = holder.itemView;
            boolean own = !AprsCallsigns.clean(event.getFromCallsign()).equals(peer);
            View bubble = row.findViewById(R.id.aprsBubble);
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) bubble.getLayoutParams();
            params.gravity = own ? Gravity.END : Gravity.START;
            params.setMarginStart(own ? dp(32) : 0);
            params.setMarginEnd(own ? 0 : dp(32));
            bubble.setLayoutParams(params);
            row.<TextView>findViewById(R.id.aprsBubbleText).setText(event.getBody());
            int state = APRSAdapter.displayedDeliveryState(event.getDeliveryState(), retryMessages);
            boolean madeUp = simulated.contains(event.getId());
            String mark = madeUp ? activity.getString(R.string.simulator) + " · " : "";
            row.<TextView>findViewById(R.id.aprsBubbleMeta)
                .setText(mark + (own ? activity.getString(stateText(state)) + " · " + time(event) : time(event)));
            bubble.setContentDescription(mark + (own ? activity.getString(stateText(state)) : peer) + ". "
                + event.getBody() + ". " + time(event));
            bubble.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.aprs_delete_message_title)
                    .setNegativeButton(R.string.cancel_display, null)
                    .setPositiveButton(R.string.delete,
                        (dialog, which) -> delete(Collections.singletonList(event.getId())))
                    .show();
                return true;
            });
            View resend = row.findViewById(R.id.aprsBubbleResend);
            boolean again = own && host.canSend() && connected() && sameKindOfRadio(madeUp, host.isSimulator())
                && (state == AprsEvent.DELIVERY_FAILED || state == AprsEvent.DELIVERY_REJECTED);
            resend.setVisibility(again ? View.VISIBLE : View.GONE);
            resend.setOnClickListener(v -> host.sendMessageAgain(peer, event.getBody(), event.getId()));
        }

        private int dp(int value) {
            return Math.round(value * activity.getResources().getDisplayMetrics().density);
        }

        @Override public int getItemCount() {
            return messages.size();
        }
    }

    private static int stateText(int state) {
        switch (state) {
            case AprsEvent.DELIVERY_PENDING:
                return R.string.aprs_delivery_pending;
            case AprsEvent.DELIVERY_DELIVERED:
                return R.string.aprs_delivery_delivered;
            case AprsEvent.DELIVERY_REJECTED:
                return R.string.aprs_delivery_rejected;
            case AprsEvent.DELIVERY_FAILED:
                return R.string.aprs_delivery_failed;
            default:
                return R.string.aprs_sent;
        }
    }
}
