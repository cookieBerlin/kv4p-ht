package com.vagell.kv4pht.radio;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.service.notification.StatusBarNotification;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AprsCallsigns;
import com.vagell.kv4pht.ui.MainActivity;
import io.github.dkaukov.aprs.AprsEvent;

/** Tells of a new message to this station while the app is not on screen (ADR-0058). */
public final class MessageNotifier {
    public static final String EXTRA_PEER = "aprsChatPeer";
    /** Keeps clear of the notification of the service. */
    private static final int FIRST_ID = 1000;

    private MessageNotifier() { }

    /** For a chat that is opened: what told of it has been seen. */
    public static void cancel(Context context, String peer) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (StatusBarNotification shown : manager.getActiveNotifications()) {
            if (peer.equals(shown.getTag())) manager.cancel(shown.getTag(), shown.getId());
        }
    }

    static void show(Context context, AprsEvent event, String own, boolean enabled, boolean onScreen) {
        if (!enabled || onScreen || event.getType() != AprsEvent.MESSAGE_TYPE
                || !AprsCallsigns.isMessageTo(event.getFromCallsign(), event.getToCallsign(), own)
                // Also false while the permission of Android 13 is missing.
                || !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return;
        }
        String sender = AprsCallsigns.clean(event.getFromCallsign());
        int id = FIRST_ID + (int) event.getId();
        Intent intent = new Intent(context, MainActivity.class)
            .setAction(RadioAudioService.INTENT_OPEN_CHAT)
            .putExtra(EXTRA_PEER, sender)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        context.getSystemService(NotificationManager.class).notify(sender, id,
            new NotificationCompat.Builder(context, RadioAudioService.MESSAGE_NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_chat_notification)
                .setContentTitle(sender)
                .setContentText(event.getBody())
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(PendingIntent.getActivity(context, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }
}
