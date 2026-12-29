package com.vagell.kv4pht.ui;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.radio.TransmitPermission;

import java.util.function.Consumer;

/**
 * Asked at a start without a callsign: transmit with one, or only listen. It closes only with a
 * choice (ADR-0047).
 */
final class StationQuestion {
    interface Choice {
        void made(String callsign, boolean listenOnly);
    }

    private StationQuestion() {
    }

    /** {@code typed} is what was entered before the screen was built anew. */
    static AlertDialog show(Activity activity, String typed, Consumer<String> onTyped, Choice choice) {
        View form = LayoutInflater.from(activity).inflate(R.layout.dialog_station_setup, null);
        EditText callsign = form.findViewById(R.id.stationCallsign);
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.station_title)
            .setView(form)
            .setCancelable(false)
            .setPositiveButton(R.string.station_continue, (d, which) -> choice.made(
                TransmitPermission.cleanCallsign(callsign.getText().toString()), false))
            .setNegativeButton(R.string.listen_only, (d, which) -> choice.made("", true))
            .show();
        View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        callsign.setText(typed);
        confirm.setEnabled(!TransmitPermission.cleanCallsign(typed).isEmpty());
        callsign.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // Only the result matters.
            }

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                // Only the result matters.
            }

            @Override public void afterTextChanged(Editable text) {
                onTyped.accept(text.toString());
                confirm.setEnabled(!TransmitPermission.cleanCallsign(text.toString()).isEmpty());
            }
        });
        return dialog;
    }
}
