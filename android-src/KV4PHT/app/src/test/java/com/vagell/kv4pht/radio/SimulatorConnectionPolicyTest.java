package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.Test;

public class SimulatorConnectionPolicyTest {
    private static RadioDeviceInfo device(RadioDeviceInfo.Kind kind, boolean paired) {
        return new RadioDeviceInfo(kind, kind.name(), "", "", paired, false, false, true, FirmwareStatus.OK, 0);
    }

    private static ConnectionPolicy.Input chosen() {
        ConnectionPolicy.Input input = new ConnectionPolicy.Input();
        input.simulatorChosen = true;
        input.bluetoothReady = true;
        return input;
    }

    @Test public void theChosenSimulatorIsConnected() {
        assertTrue(ConnectionPolicy.decide(chosen()).connectSimulator);
    }

    @Test public void theSimulatorIsNeverChosenByItself() {
        ConnectionPolicy.Input input = new ConnectionPolicy.Input();
        assertFalse(ConnectionPolicy.decide(input).connectSimulator);
        input.bluetoothReady = true;
        input.scanning = true;
        assertFalse(ConnectionPolicy.decide(input).connectSimulator);
    }

    @Test public void whileItIsChosenNoRealRadioConnectsByItself() {
        ConnectionPolicy.Input input = chosen();
        input.usbDevices = List.of(device(RadioDeviceInfo.Kind.USB, false));
        input.visibleBleDevices = List.of(device(RadioDeviceInfo.Kind.BLE, true));
        input.pairedAddresses = Set.of("BLE");
        input.suppressedAddresses = Set.of();
        input.scanning = true;
        input.activeDevice = device(RadioDeviceInfo.Kind.SIMULATOR, false);
        ConnectionPolicy.Decision decision = ConnectionPolicy.decide(input);
        assertNull(decision.connectUsbId);
        assertNull(decision.connectBleAddress);
        assertFalse(decision.connectSimulator);
        assertTrue(decision.stopScan);
    }

    @Test public void theConnectScreenStillFindsRealRadios() {
        ConnectionPolicy.Input input = chosen();
        input.activeDevice = device(RadioDeviceInfo.Kind.SIMULATOR, false);
        input.scanForeground = true;
        assertTrue(ConnectionPolicy.decide(input).startScan);
        input.scanning = true;
        assertFalse(ConnectionPolicy.decide(input).hasAction());
    }

    @Test public void aLostSimulatorWaitsForTheUser() {
        ConnectionPolicy.Input input = chosen();
        input.simulatorHeld = true;
        input.usbDevices = List.of(device(RadioDeviceInfo.Kind.USB, false));
        ConnectionPolicy.Decision decision = ConnectionPolicy.decide(input);
        assertFalse(decision.hasAction());
        assertNotNull(decision);
    }
}
