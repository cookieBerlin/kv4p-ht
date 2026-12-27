package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.view.View;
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
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The filter notice, the rows and their actions on the APRS page. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32, qualifiers = "en-rGB")
public class AprsPageTest {
    private final List<String> filled = new ArrayList<>();
    private MainActivity activity;
    private APRSAdapter adapter;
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
}
