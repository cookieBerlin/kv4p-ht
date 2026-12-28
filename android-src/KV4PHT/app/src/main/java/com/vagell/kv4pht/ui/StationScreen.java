package com.vagell.kv4pht.ui;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.radio.TransmitPermission;

/**
 * What the home screen shows of what may not be done: without permission to transmit, PTT gives
 * way to the reason and no message can be written (ADR-0047); without APRS, its chat goes
 * (ADR-0066). The service enforces both; this only hides.
 */
final class StationScreen {
    private StationScreen() {
    }

    static void apply(Activity activity, String callsign, boolean listenOnly, boolean aprsEnabled) {
        boolean canSend = TransmitPermission.canSendOnAir(callsign, listenOnly);
        activity.findViewById(R.id.pttButton).setVisibility(canSend ? View.VISIBLE : View.INVISIBLE);
        TextView noTransmit = activity.findViewById(R.id.noTransmitButton);
        noTransmit.setVisibility(canSend ? View.GONE : View.VISIBLE);
        noTransmit.setText(listenOnly ? R.string.listen_only : R.string.no_callsign);

        activity.findViewById(R.id.aprsCompose).setVisibility(canSend ? View.VISIBLE : View.GONE);
        TextView note = activity.findViewById(R.id.aprsBlockedNote);
        note.setVisibility(canSend ? View.GONE : View.VISIBLE);
        note.setText(listenOnly ? R.string.aprs_listen_only_note : R.string.no_transmit_no_callsign);

        BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigationView);
        navigation.getMenu().findItem(R.id.text_chat_mode).setVisible(aprsEnabled);
    }
}
