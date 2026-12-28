package com.vagell.kv4pht.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.radio.RadioAudioService;
import com.vagell.kv4pht.radio.RadioConnectionState;
import com.vagell.kv4pht.radio.RadioServiceConnector;
import com.vagell.kv4pht.radio.SimulatorPacket;
import com.vagell.kv4pht.radio.SimulatorSession;
import com.vagell.kv4pht.radio.SimulatorSettings;
import com.vagell.kv4pht.radio.SimulatorSignal;
import com.vagell.kv4pht.radio.SimulatorStation;
import java.util.function.IntConsumer;

/** The simulated radio: how it behaves, what happens to it, and the way back to a real one. */
public class SimulatorActivity extends AppCompatActivity {
    private static final int[] REPLY_DELAYS = {2, 10, 30, 60, 300};
    private static final long REFRESH_MS = 500;

    private RadioServiceConnector serviceConnector;
    private RadioAudioService service;
    private LiveData<RadioConnectionState> state;
    private final Observer<RadioConnectionState> observer = value -> render();
    /** A running signal ramp changes the signal without a new connection state. */
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            render();
            findViewById(R.id.simulatorTopLevelView).postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_simulator);
        serviceConnector = new RadioServiceConnector(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        serviceConnector.bind(this::attach);
        findViewById(R.id.simulatorTopLevelView).post(refresh);
    }

    @Override
    protected void onStop() {
        findViewById(R.id.simulatorTopLevelView).removeCallbacks(refresh);
        if (state != null) {
            state.removeObserver(observer);
            state = null;
        }
        serviceConnector.unbind();
        service = null;
        super.onStop();
    }

    void attach(RadioAudioService radioAudioService) {
        service = radioAudioService;
        state = service.getConnectionState();
        state.observe(this, observer);
        bindClicks();
        render();
    }

    private void bindClicks() {
        onSettings(R.id.simulatorBandVhf, s -> s.withBand(SimulatorSettings.Band.VHF));
        onSettings(R.id.simulatorBandUhf, s -> s.withBand(SimulatorSettings.Band.UHF));
        onSettings(R.id.simulatorFirmwareCurrent, s -> s.withFirmware(SimulatorSettings.Firmware.CURRENT));
        onSettings(R.id.simulatorFirmwareOld, s -> s.withFirmware(SimulatorSettings.Firmware.OLD));
        onSettings(R.id.simulatorPowerSwitch, s -> s.withPowerSwitch(isChecked(R.id.simulatorPowerSwitch)));
        onSettings(R.id.simulatorRadioModule, s -> s.withRadioModule(isChecked(R.id.simulatorRadioModule)));
        onSettings(R.id.simulatorAnswers, s -> s.withAnswers(isChecked(R.id.simulatorAnswers)));
        on(R.id.simulatorReconnect, () -> service.connectSimulator());
        on(R.id.simulatorSignal, this::chooseSignal);
        on(R.id.simulatorRamp, () -> session().toggleRamp());
        on(R.id.simulatorLose, () -> session().loseConnection());
        on(R.id.simulatorAnswer, this::chooseAnswer);
        on(R.id.simulatorReplyDelay, this::chooseDelay);
        on(R.id.simulatorReceiveMessage, () -> service.simulateAprsPacket(SimulatorPacket.MESSAGE));
        on(R.id.simulatorReceivePosition, () -> service.simulateAprsPacket(SimulatorPacket.POSITION));
        on(R.id.simulatorReceiveObject, () -> service.simulateAprsPacket(SimulatorPacket.OBJECT));
        on(R.id.simulatorReceiveWeather, () -> service.simulateAprsPacket(SimulatorPacket.WEATHER));
        on(R.id.simulatorReceiveStatus, () -> service.simulateAprsPacket(SimulatorPacket.STATUS));
        on(R.id.simulatorRealRadio, () -> {
            service.disconnectSimulator();
            startActivity(new Intent(this, ConnectRadioActivity.class));
            finish();
        });
    }

    private interface Change {
        SimulatorSettings apply(SimulatorSettings settings);
    }

    private void onSettings(int id, Change change) {
        on(id, () -> session().setSettings(change.apply(session().getSettings())));
    }

    private void on(int id, Runnable action) {
        findViewById(id).setOnClickListener(view -> {
            if (service != null) {
                action.run();
                render();
            }
        });
    }

    private SimulatorSession session() {
        return service.getSimulator();
    }

    private boolean isChecked(int id) {
        return ((CompoundButton) findViewById(id)).isChecked();
    }

    private void check(int id, boolean checked) {
        ((CompoundButton) findViewById(id)).setChecked(checked);
    }

    private void text(int id, CharSequence text) {
        ((Button) findViewById(id)).setText(text);
    }

    private void render() {
        if (service == null) {
            return;
        }
        SimulatorSession session = session();
        SimulatorSettings settings = session.getSettings();
        check(R.id.simulatorBandVhf, settings.getBand() == SimulatorSettings.Band.VHF);
        check(R.id.simulatorBandUhf, settings.getBand() == SimulatorSettings.Band.UHF);
        check(R.id.simulatorFirmwareCurrent, settings.getFirmware() == SimulatorSettings.Firmware.CURRENT);
        check(R.id.simulatorFirmwareOld, settings.getFirmware() == SimulatorSettings.Firmware.OLD);
        check(R.id.simulatorPowerSwitch, settings.isPowerSwitch());
        check(R.id.simulatorRadioModule, settings.isRadioModule());
        check(R.id.simulatorAnswers, settings.isAnswers());

        boolean connected = session.isConnected();
        text(R.id.simulatorReconnect, getString(connected
            ? R.string.simulator_reconnect : R.string.connect_radio_connect));
        for (int id : new int[] {R.id.simulatorSignal, R.id.simulatorRamp, R.id.simulatorLose,
                R.id.simulatorReceiveMessage, R.id.simulatorReceivePosition, R.id.simulatorReceiveObject,
                R.id.simulatorReceiveWeather, R.id.simulatorReceiveStatus}) {
            findViewById(id).setEnabled(connected);
        }
        findViewById(R.id.simulatorUnavailable).setVisibility(connected ? View.GONE : View.VISIBLE);
        text(R.id.simulatorSignal, getString(R.string.simulator_signal, signalName(session.getSignal())));
        text(R.id.simulatorRamp, getString(session.isRampRunning()
            ? R.string.simulator_ramp_stop : R.string.simulator_ramp));
        text(R.id.simulatorAnswer, getString(R.string.simulator_answer,
            getResources().getStringArray(R.array.simulator_answers)[session.getAnswering().ordinal()]));
        text(R.id.simulatorReplyDelay, getString(R.string.simulator_reply_after,
            delayName(session.getReplyDelaySeconds())));
        findViewById(R.id.simulatorReplyDelay).setVisibility(
            session.getAnswering() == SimulatorStation.Answering.ACKNOWLEDGE_AND_REPLY ? View.VISIBLE : View.GONE);
    }

    private String signalName(SimulatorSignal signal) {
        if (signal == null) {
            return getString(R.string.simulator_signal_none);
        }
        if (signal == SimulatorSignal.OVERLOAD) {
            return getString(R.string.simulator_signal_overload);
        }
        return signal.name().replace("_PLUS_", "+");
    }

    private String delayName(int seconds) {
        return seconds < 60 ? getString(R.string.simulator_seconds, seconds)
            : getString(R.string.simulator_minutes, seconds / 60);
    }

    private void choose(int title, String[] items, int chosen, IntConsumer use) {
        new MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setSingleChoiceItems(items, chosen, (dialog, which) -> {
                if (service != null) {
                    use.accept(which);
                    render();
                }
                dialog.dismiss();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void chooseSignal() {
        SimulatorSignal[] signals = SimulatorSignal.values();
        String[] names = new String[signals.length + 1];
        names[0] = signalName(null);
        for (SimulatorSignal signal : signals) {
            names[signal.ordinal() + 1] = signalName(signal);
        }
        SimulatorSignal current = session().getSignal();
        choose(R.string.simulator_signal_title, names, current == null ? 0 : current.ordinal() + 1,
            which -> session().setSignal(which == 0 ? null : signals[which - 1]));
    }

    private void chooseAnswer() {
        choose(R.string.simulator_answer_title, getResources().getStringArray(R.array.simulator_answers),
            session().getAnswering().ordinal(), which -> session().setAnswering(
                SimulatorStation.Answering.values()[which], session().getReplyDelaySeconds()));
    }

    private void chooseDelay() {
        String[] names = new String[REPLY_DELAYS.length];
        int chosen = 0;
        for (int i = 0; i < REPLY_DELAYS.length; i++) {
            names[i] = delayName(REPLY_DELAYS[i]);
            if (REPLY_DELAYS[i] == session().getReplyDelaySeconds()) {
                chosen = i;
            }
        }
        choose(R.string.simulator_reply_after_title, names, chosen,
            which -> session().setAnswering(session().getAnswering(), REPLY_DELAYS[which]));
    }
}
