/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program. If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.radio;

import androidx.annotation.Nullable;

import java.util.EnumMap;
import java.util.Map;

/** The two VFOs: each keeps its own simplex frequency, and one of them is active. */
public final class VfoState {
    public enum Slot { A, B }

    private static final String VHF_DEFAULT = "144.0000";
    private static final String UHF_DEFAULT = "435.0000";

    private final Map<Slot, String> frequencies = new EnumMap<>(Slot.class);
    private Slot active = Slot.A;
    private boolean restored;
    private String tunedBeforeRestore;

    /** Takes over the stored settings; only the first call counts. */
    public void restore(@Nullable String frequencyA, @Nullable String frequencyB,
                        @Nullable String activeSlot) {
        if (restored) return;
        restored = true;
        if (frequencyA != null) frequencies.put(Slot.A, frequencyA);
        if (frequencyB != null) frequencies.put(Slot.B, frequencyB);
        active = Slot.B.name().equals(activeSlot) ? Slot.B : Slot.A;
        if (tunedBeforeRestore != null) frequencies.put(active, tunedBeforeRestore);
    }

    public boolean isRestored() {
        return restored;
    }

    public Slot active() {
        return active;
    }

    public void select(Slot slot) {
        active = slot;
    }

    /** The radio is on a simplex frequency: it belongs to the active VFO. */
    public void tuned(String frequency) {
        if (restored) {
            frequencies.put(active, frequency);
        } else {
            tunedBeforeRestore = frequency;
        }
    }

    /** The stored frequency of a VFO; the module's default if it has none the module can tune. */
    public String frequency(Slot slot, float min, float max) {
        String stored = frequencies.get(slot);
        if (stored != null) {
            try {
                float value = Float.parseFloat(stored);
                if (value >= min && value <= max) return stored;
            } catch (NumberFormatException ignored) {
                // Fall through to the default.
            }
        }
        // As the firmware's moduleDefaultRadioFreq().
        return min >= 300 ? UHF_DEFAULT : VHF_DEFAULT;
    }
}
