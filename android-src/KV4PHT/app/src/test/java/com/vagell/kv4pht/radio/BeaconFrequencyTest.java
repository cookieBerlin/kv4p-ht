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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.vagell.kv4pht.radio.RadioAudioService.RadioModuleType;
import org.junit.Test;

public class BeaconFrequencyTest {
    @Test public void vhfWithoutChoiceUsesTheAprsFrequency() {
        assertEquals("144.8000", BeaconFrequency.resolve(null, RadioModuleType.VHF));
    }

    @Test public void uhfWithoutChoiceHasNone() {
        assertNull(BeaconFrequency.resolve(null, RadioModuleType.UHF));
        assertNull(BeaconFrequency.resolve(null, RadioModuleType.UNKNOWN));
    }

    /** "Current" was stored by the database migration without the user asking for it. */
    @Test public void legacyCurrentCountsAsNoChoice() {
        assertEquals("144.8000", BeaconFrequency.resolve("Current", RadioModuleType.VHF));
        assertNull(BeaconFrequency.resolve("Current", RadioModuleType.UHF));
    }

    @Test public void explicitChoicesAreKept() {
        assertEquals("144.3900", BeaconFrequency.resolve("144.3900", RadioModuleType.VHF));
        assertEquals("439.1000", BeaconFrequency.resolve("439.1000", RadioModuleType.UHF));
        assertEquals(BeaconFrequency.TUNED,
            BeaconFrequency.resolve(BeaconFrequency.TUNED, RadioModuleType.UHF));
        assertTrue(BeaconFrequency.isTunedChannel(BeaconFrequency.TUNED));
        assertFalse(BeaconFrequency.isTunedChannel("144.8000"));
    }
}
