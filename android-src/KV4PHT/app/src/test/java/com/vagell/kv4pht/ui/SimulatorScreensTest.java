package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.TextView;
import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.radio.FirmwareStatus;
import com.vagell.kv4pht.radio.RadioAudioService;
import com.vagell.kv4pht.radio.RadioConnectionState;
import com.vagell.kv4pht.radio.RadioDeviceInfo;
import com.vagell.kv4pht.radio.SimulatorSettings;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What the user sees of the simulator. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class SimulatorScreensTest {
    @Rule public final InstantTaskExecutorRule liveDataRule = new InstantTaskExecutorRule();

    private static RadioConnectionState state(boolean chosen, boolean connected) {
        RadioDeviceInfo simulator = new RadioDeviceInfo(RadioDeviceInfo.Kind.SIMULATOR, "simulator", "Simulator",
            "", false, connected, false, true, FirmwareStatus.OK, 0);
        return new RadioConnectionState(connected ? simulator : null, List.of(), List.of(), List.of(), false, true,
            null, null, simulator, chosen);
    }

    @Test public void theBannerShowsWheneverTheSimulatorIsChosen() {
        TextView banner = new TextView(Robolectric.buildActivity(android.app.Activity.class).get());
        SimulatorBanner.show(banner, state(false, false));
        assertEquals(View.GONE, banner.getVisibility());

        SimulatorBanner.show(banner, state(true, true));
        assertEquals(View.VISIBLE, banner.getVisibility());
        assertEquals("Simulator: nothing is transmitted", banner.getText().toString());

        SimulatorBanner.show(banner, state(true, false));
        assertEquals("Simulator: not connected", banner.getText().toString());
    }

    @Test public void largeTextPutsTheActionBelowAndKeepsTheNameWhole() {
        org.robolectric.RuntimeEnvironment.setQualifiers("en-w360dp-h760dp-hdpi");
        org.robolectric.RuntimeEnvironment.setFontScale(2f);
        android.app.Activity activity = Robolectric.buildActivity(android.app.Activity.class).get();
        activity.setTheme(R.style.Theme_KV4PHT);
        View row = activity.getLayoutInflater().inflate(R.layout.item_radio_device, null);
        TextView name = row.findViewById(R.id.deviceName);
        name.setText("Simulator");
        TextView detail = row.findViewById(R.id.deviceDetail);
        detail.setText("Simulated radio – nothing is transmitted");
        detail.setVisibility(View.VISIBLE);
        TextView action = row.findViewById(R.id.deviceAction);
        action.setText("Disconnect");
        row.measure(View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, 540, row.getMeasuredHeight());

        View texts = (View) name.getParent();
        View actions = (View) action.getParent();
        assertTrue(actions.getTop() >= texts.getBottom());
        assertTrue(texts.getRight() <= 540);
        assertEquals(1, name.getLineCount());
        assertEquals(0, name.getLayout().getEllipsisCount(0));
    }

    @Test public void theChoicesChangeTheSimulatedRadio() {
        RadioAudioService service = Robolectric.buildService(RadioAudioService.class).get();
        SimulatorActivity activity = Robolectric.buildActivity(SimulatorActivity.class).create().get();
        activity.attach(service);

        activity.findViewById(R.id.simulatorBandUhf).performClick();
        activity.findViewById(R.id.simulatorFirmwareOld).performClick();
        activity.findViewById(R.id.simulatorRadioModule).performClick();

        SimulatorSettings settings = service.getSimulator().getSettings();
        assertEquals(SimulatorSettings.Band.UHF, settings.getBand());
        assertEquals(SimulatorSettings.Firmware.OLD, settings.getFirmware());
        assertFalse(settings.isRadioModule());
        assertTrue(settings.isPowerSwitch());
    }

    @Test public void actionsNeedAConnectedSimulator() {
        SimulatorActivity activity = Robolectric.buildActivity(SimulatorActivity.class).create().get();
        activity.attach(Robolectric.buildService(RadioAudioService.class).get());
        for (int id : new int[] {R.id.simulatorSignal, R.id.simulatorRamp, R.id.simulatorLose,
                R.id.simulatorReceiveMessage, R.id.simulatorReceiveStatus}) {
            assertFalse(activity.findViewById(id).isEnabled());
        }
        assertTrue(activity.findViewById(R.id.simulatorAnswer).isEnabled());
        assertEquals("Connect", ((TextView) activity.findViewById(R.id.simulatorReconnect)).getText().toString());
    }
}
