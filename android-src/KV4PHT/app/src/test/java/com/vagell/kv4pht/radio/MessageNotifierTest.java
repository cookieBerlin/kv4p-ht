package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import io.github.dkaukov.aprs.AprsEvent;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Which message the user is told of, and where a tap leads (ADR-0058). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class MessageNotifierTest {
    private Application context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
    }

    private static AprsEvent message(long id, String from, String to) {
        return AprsEvent.builder().id(id).type(AprsEvent.MESSAGE_TYPE).fromCallsign(from).toCallsign(to)
            .body("Hello").build();
    }

    private NotificationManager manager() {
        return context.getSystemService(NotificationManager.class);
    }

    private int shown() {
        return shadowOf(manager()).size();
    }

    @Test public void aMessageToAnySsidOfMineIsShownAndOpensItsChat() {
        MessageNotifier.show(context, message(5, "N2CALL-7", "N0CALL-9"), "N0CALL", true, false);
        Notification notification = shadowOf(manager()).getAllNotifications().get(0);
        assertEquals("N2CALL-7", notification.extras.getString(Notification.EXTRA_TITLE));
        assertEquals("Hello", notification.extras.getString(Notification.EXTRA_TEXT));
        Intent tap = shadowOf(notification.contentIntent).getSavedIntent();
        assertEquals(RadioAudioService.INTENT_OPEN_CHAT, tap.getAction());
        assertEquals("N2CALL-7", tap.getStringExtra(MessageNotifier.EXTRA_PEER));
    }

    @Test public void eachMessageHasItsOwnNotification() {
        MessageNotifier.show(context, message(5, "N2CALL", "N0CALL"), "N0CALL", true, false);
        MessageNotifier.show(context, message(6, "N2CALL", "N0CALL"), "N0CALL", true, false);
        assertEquals(2, shown());
    }

    @Test public void openingAChatTakesAwayItsNotificationsOnly() {
        MessageNotifier.show(context, message(5, "N2CALL", "N0CALL"), "N0CALL", true, false);
        MessageNotifier.show(context, message(6, "N2CALL", "N0CALL"), "N0CALL", true, false);
        MessageNotifier.show(context, message(7, "N4CALL", "N0CALL"), "N0CALL", true, false);
        MessageNotifier.cancel(context, "N2CALL");
        assertEquals(1, shown());
    }

    @Test public void nothingWhileTheAppIsOnScreenOrSwitchedOffOrNotForMe() {
        MessageNotifier.show(context, message(1, "N2CALL", "N0CALL"), "N0CALL", true, true);
        MessageNotifier.show(context, message(2, "N2CALL", "N0CALL"), "N0CALL", false, false);
        MessageNotifier.show(context, message(3, "N2CALL", "N4CALL"), "N0CALL", true, false);
        MessageNotifier.show(context, message(4, "N0CALL", "N0CALL"), "N0CALL", true, false);
        assertEquals(0, shown());
    }

    @Test public void nothingWhileTheSystemBlocksNotifications() {
        shadowOf(manager()).setNotificationsEnabled(false);
        MessageNotifier.show(context, message(1, "N2CALL", "N0CALL"), "N0CALL", true, false);
        assertEquals(0, shown());
    }
}
