package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.AprsFeedRow;
import com.vagell.kv4pht.data.AprsListFilter;
import com.vagell.kv4pht.radio.RadioAudioService;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** The filter notice, the rows and their actions on the APRS page. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32, qualifiers = "en-rGB")
public class AprsPageTest {
    private final List<String> filled = new ArrayList<>();
    private MainActivity activity;
    private APRSAdapter adapter;
    private boolean connected;
    private final List<String> sent = new ArrayList<>();
    private Consumer<Boolean> answer;
    private AprsPage page;
    private boolean canSend = true;
    private boolean onScreen;

    @Before public void build() {
        activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setTheme(R.style.Theme_KV4PHT);
        activity.setContentView(R.layout.activity_main);
        adapter = new APRSAdapter(id -> { });
        page = new AprsPage(activity, new AprsPage.Host() {
            @Override public RadioAudioService service() {
                return null;
            }
            @Override public String callsign() {
                return "N0CALL";
            }
            @Override public boolean canSend() {
                return canSend;
            }
            @Override public boolean isOnScreen() {
                return onScreen;
            }
            @Override public void fillRecipient(String callsign) {
                filled.add(callsign);
            }
            @Override public void requestLocation(Runnable granted) { }
            @Override public boolean isAppInFront() {
                return onScreen;
            }
            @Override public boolean isRadioConnected() {
                return connected;
            }
            @Override public void sendMessage(String to, String text, Consumer<Boolean> done) {
                sent.add(to + " " + text);
                answer = done;
            }
            @Override public void sendMessageAgain(String to, String text, long replacedId) {
                sent.add("again " + replacedId);
            }
            @Override public boolean listenOnly() {
                return !canSend;
            }
        }, AppDatabase.getInstance(activity), adapter);
    }

    private String text(int id) {
        return activity.<TextView>findViewById(id).getText().toString();
    }

    private static AprsEvent message(String from, String to) {
        return AprsEvent.builder().type(AprsEvent.MESSAGE_TYPE).fromCallsign(from).toCallsign(to)
            .body("Hello").packetCount(3).build();
    }

    private View row(AprsEvent event, boolean stored) {
        AprsFeedRow row = new AprsFeedRow();
        row.event = event;
        row.stored = stored;
        adapter.setAprsFeed(Collections.singletonList(row));
        APRSAdapter.APRSViewHolder holder = adapter.createViewHolder(new FrameLayout(activity), event.getType());
        adapter.bindViewHolder(holder, 0);
        return holder.itemView;
    }

    @Test public void aStoredFilterIsNamedAboveTheListAndCanBeCleared() {
        Map<String, String> settings = new HashMap<>();
        settings.put(AppSetting.SETTING_APRS_LIST_FILTER, new AprsListFilter("n2",
            Collections.singleton(AprsEvent.WEATHER_TYPE), false).encode());
        page.applySettings(settings);

        assertEquals(View.VISIBLE, activity.findViewById(R.id.aprsFilterNotice).getVisibility());
        assertEquals("Filter: N2, Weather", text(R.id.aprsFilterSummary));
        page.onFeed(Collections.emptyList());
        assertEquals(activity.getString(R.string.aprs_empty_filtered), text(R.id.aprsEmpty));

        activity.findViewById(R.id.aprsClearFilter).performClick();
        assertEquals(View.GONE, activity.findViewById(R.id.aprsFilterNotice).getVisibility());
    }

    @Test public void aRowSaysWhetherItIsKeptHowOftenItCameAndHowFarItIs() {
        page.setPosition(0, 0);
        AprsEvent far = AprsEvent.builder().type(AprsEvent.POSITION_TYPE).fromCallsign("N2CALL")
            .positionLat(1).positionLong(0).packetCount(3).build();
        View row = row(far, false);
        assertEquals("×3", row.<TextView>findViewById(R.id.aprsCount).getText().toString());
        assertEquals("111.2 km N".replace("km", "mi").replace("111.2", "69.1"),
            row.<TextView>findViewById(R.id.aprsDistance).getText().toString());
        assertEquals(activity.getString(R.string.aprs_not_stored),
            row.findViewById(R.id.aprsStored).getContentDescription());
        assertNull(page.distance(far.toBuilder().fromCallsign("N0CALL").build()));
    }

    @Test public void aSimulatedPacketSaysSo() {
        AprsFeedRow simulated = new AprsFeedRow();
        simulated.event = message("N1CALL", "N0CALL");
        simulated.simulated = true;
        adapter.setAprsFeed(Collections.singletonList(simulated));
        APRSAdapter.APRSViewHolder holder =
            adapter.createViewHolder(new FrameLayout(activity), AprsEvent.MESSAGE_TYPE);
        adapter.bindViewHolder(holder, 0);
        assertEquals(View.VISIBLE, holder.itemView.findViewById(R.id.aprsSimulated).getVisibility());
        assertEquals(View.GONE, row(message("N2CALL", "N0CALL"), true)
            .findViewById(R.id.aprsSimulated).getVisibility());
    }

    @Test public void aMessageIsSentAgainOnlyTheWayItWasSent() {
        assertTrue(AprsChatPage.sameKindOfRadio(false, false));
        assertTrue(AprsChatPage.sameKindOfRadio(true, true));
        assertFalse(AprsChatPage.sameKindOfRadio(true, false));
        assertFalse(AprsChatPage.sameKindOfRadio(false, true));
    }

    @Test public void aTapOnAMessageOfAChatOpensItAndOtherwiseFillsInTheSender() {
        row(message("N2CALL-5", "N0CALL"), true).performClick();
        assertEquals("N2CALL-5", text(R.id.aprsChatTitle));
        assertEquals(View.VISIBLE, activity.findViewById(R.id.aprsConversation).getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.aprsPacketsPane).getVisibility());
        row(message("N4CALL", "BLN1CQ"), true).performClick();
        canSend = false;
        row(message("N6CALL", "BLN1CQ"), true).performClick();
        assertEquals(Collections.singletonList("N4CALL"), filled);
    }

    @Test public void theRowMenuOffersReplyAndTheChatForMessagesAndDeleteForAll() {
        PopupMenu menu = new PopupMenu(activity, new View(activity));
        page.addRowActions(menu.getMenu(), message("N2CALL", "N0CALL"));
        assertEquals(3, menu.getMenu().size());
        menu.getMenu().clear();
        page.addRowActions(menu.getMenu(), AprsEvent.builder().type(AprsEvent.POSITION_TYPE).build());
        assertEquals(1, menu.getMenu().size());
    }

    @Test public void theChatsListCountsWhatIsUnreadUntilTheChatIsOnScreen() {
        AprsChatPage chats = page.chats();
        chats.show(Collections.singletonList(AprsEvent.builder().id(1).type(AprsEvent.MESSAGE_TYPE)
            .fromCallsign("N2CALL").toCallsign("N0CALL").body("Hello").firstSeenMs(5).build()),
            Collections.emptySet());
        assertEquals("Chats (1)", text(R.id.aprsModeChats));
        assertEquals(1, ((BottomNavigationView) activity.findViewById(R.id.bottomNavigationView))
            .getBadge(R.id.text_chat_mode).getNumber());
        chats.open("N2CALL");
        // Not on screen: still unread.
        assertEquals("Chats (1)", text(R.id.aprsModeChats));
        onScreen = true;
        chats.render();
        assertEquals("Chats", text(R.id.aprsModeChats));
        assertNull(((BottomNavigationView) activity.findViewById(R.id.bottomNavigationView))
            .getBadge(R.id.text_chat_mode));
    }

    @Test public void aChatSaysWhyNothingCanBeSent() {
        canSend = false;
        page.openChat("N2CALL");
        assertEquals(activity.getString(R.string.aprs_listen_only_note), text(R.id.aprsChatBlocked));
        assertEquals(View.GONE, activity.findViewById(R.id.aprsChatInputRow).getVisibility());
        canSend = true;
        page.refresh();
        assertEquals(activity.getString(R.string.aprs_chat_not_connected), text(R.id.aprsChatBlocked));
    }

    @Test public void theChatKeepsTheTextUntilItIsTaken() {
        connected = true;
        page.openChat("N2CALL");
        EditText input = activity.findViewById(R.id.aprsChatInput);
        input.setText("Hello");
        activity.findViewById(R.id.aprsChatSend).performClick();
        activity.findViewById(R.id.aprsChatSend).performClick();
        assertEquals(Collections.singletonList("N2CALL Hello"), sent);
        assertEquals("Hello", input.getText().toString());
        answer.accept(false);
        assertEquals("Hello", input.getText().toString());
        activity.findViewById(R.id.aprsChatSend).performClick();
        answer.accept(true);
        assertEquals("", input.getText().toString());
    }

    @Test public void openingAChatTakesAwayItsNotification() {
        NotificationManager manager = activity.getSystemService(NotificationManager.class);
        manager.notify("N2CALL", 1, new Notification());
        page.openChat("N2CALL");
        assertEquals(1, shadowOf(manager).size());
        onScreen = true;
        page.refresh();
        assertEquals(0, shadowOf(manager).size());
    }

    @Test public void aConnectingRadioAsksForNotificationsOnce() {
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 33);
        try {
            onScreen = true;
            page.onRadioConnected();
            assertNull(shadowOf(activity).getLastRequestedPermission());
            page.applySettings(new HashMap<>());
            assertEquals(Manifest.permission.POST_NOTIFICATIONS,
                shadowOf(activity).getLastRequestedPermission().requestedPermissions[0]);
            page.onNotificationsAnswered(new int[] {PackageManager.PERMISSION_DENIED});
            activity.requestPermissions(new String[] {"none"}, 1);
            page.onRadioConnected();
            page.applySettings(new HashMap<>());
            assertEquals("none", shadowOf(activity).getLastRequestedPermission().requestedPermissions[0]);
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 32);
        }
    }

    @Test public void theFilterAndItsClearButtonStandWithTheTools() {
        View tools = activity.findViewById(R.id.aprsPacketTools);
        assertSame(tools, activity.findViewById(R.id.aprsFilterNotice).getParent());
        assertSame(activity.findViewById(R.id.aprsFilterNotice),
            activity.findViewById(R.id.aprsClearFilter).getParent());
    }

    @Test public void anExportSurvivesTheScreenBeingMadeAgain() {
        page.setFilter(new AprsListFilter("n2", Collections.emptySet(), false));
        page.startExport(AprsExport.RAW);
        Bundle state = new Bundle();
        page.save(state);
        page.setFilter(AprsListFilter.NONE);
        page.startExport(AprsExport.CSV);
        page.restore(state);
        assertEquals(AprsExport.RAW, page.exportFormat());
        assertEquals("N2", page.exportFilter().term());
    }

    @Test public void theUnreadCountCanBeReadOnTheDarkBackground() {
        // The lightest colour of the background gradient.
        double background = luminance(0xFF3E3C3B);
        double text = luminance(activity.getColor(R.color.unread_text));
        assertTrue((text + 0.05) / (background + 0.05) >= 4.5);
    }

    private static double luminance(int color) {
        double[] weights = {0.2126, 0.7152, 0.0722};
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double c = ((color >> (16 - 8 * i)) & 0xFF) / 255.0;
            sum += weights[i] * (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    @Test public void theMapShowsThePacketsOfOneStation() {
        page.setFilter(new AprsListFilter("", Collections.emptySet(), false));
        activity.<com.google.android.material.button.MaterialButtonToggleGroup>findViewById(R.id.aprsModeToggle)
            .check(R.id.aprsModeChats);
        page.showPacketsOf("N1CALL");
        assertEquals("N1CALL", page.filter().callsign);
        assertEquals(R.id.aprsModePackets, activity
            .<com.google.android.material.button.MaterialButtonToggleGroup>findViewById(R.id.aprsModeToggle)
            .getCheckedButtonId());
    }
}
