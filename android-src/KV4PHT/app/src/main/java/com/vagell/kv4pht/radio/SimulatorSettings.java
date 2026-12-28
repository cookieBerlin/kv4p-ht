package com.vagell.kv4pht.radio;

import lombok.Value;
import lombok.With;

/** What the user can choose about the simulated radio; takes effect at the next connection (ADR-0041). */
@Value
@With
public class SimulatorSettings {
    public enum Band { VHF, UHF }

    public enum Firmware {
        /** The firmware this app flashes. */
        CURRENT,
        /** Firmware 17, which this app asks to update. */
        OLD
    }

    Band band;
    Firmware firmware;
    boolean powerSwitch;
    boolean radioModule;
    /** Otherwise the radio never sends HELLO. */
    boolean answers;

    public SimulatorSettings(Band band, Firmware firmware, boolean powerSwitch, boolean radioModule, boolean answers) {
        this.band = band;
        this.firmware = firmware;
        this.powerSwitch = powerSwitch;
        this.radioModule = radioModule;
        this.answers = answers;
    }

    public SimulatorSettings() {
        this(Band.VHF, Firmware.CURRENT, true, true, true);
    }
}
