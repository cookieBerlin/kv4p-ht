package com.vagell.kv4pht.ui;

import android.content.Intent;
import android.view.View;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.LiveData;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.radio.RadioConnectionState;

/** Says on the home screen that the radio is simulated; a tap opens the simulator's page. */
final class SimulatorBanner {
    private SimulatorBanner() {
    }

    static void observe(AppCompatActivity activity, LiveData<RadioConnectionState> state) {
        TextView banner = activity.findViewById(R.id.simulatorBanner);
        banner.setOnClickListener(view -> activity.startActivity(new Intent(activity, SimulatorActivity.class)));
        state.observe(activity, value -> show(banner, value));
    }

    static void show(TextView banner, RadioConnectionState state) {
        boolean chosen = state != null && state.isSimulatorChosen();
        banner.setVisibility(chosen ? View.VISIBLE : View.GONE);
        if (chosen) {
            banner.setText(state.getSimulator().isConnected()
                ? R.string.simulator_banner : R.string.simulator_banner_disconnected);
        }
    }
}
