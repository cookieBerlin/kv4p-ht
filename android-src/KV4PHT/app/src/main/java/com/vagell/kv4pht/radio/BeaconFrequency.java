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

/** Where position beacons go, given what the user chose. */
public final class BeaconFrequency {
    /** The stored value of an explicit choice of the tuned channel. */
    public static final String TUNED = "Tuned";
    /**
     * Stored by earlier versions for the tuned channel. The database migration to version 9 also
     * wrote it for everyone who had never chosen, so it cannot count as a choice.
     */
    private static final String LEGACY_CURRENT = "Current";
    public static final String VHF_DEFAULT = "144.8000";

    private BeaconFrequency() {
    }

    /**
     * Returns a frequency in MHz or {@link #TUNED}; null if beacons have no frequency and stay off,
     * as for a UHF module without a choice.
     */
    @Nullable
    public static String resolve(@Nullable String stored, RadioAudioService.RadioModuleType band) {
        if (stored != null && !LEGACY_CURRENT.equals(stored)) {
            return stored;
        }
        return band == RadioAudioService.RadioModuleType.VHF ? VHF_DEFAULT : null;
    }

    public static boolean isTunedChannel(@Nullable String frequency) {
        return TUNED.equals(frequency);
    }
}
