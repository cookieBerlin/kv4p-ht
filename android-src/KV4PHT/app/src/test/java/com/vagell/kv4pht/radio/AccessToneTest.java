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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class AccessToneTest {
    @Test public void offersTheFrequenciesOfTheSharedBehaviour() {
        assertArrayEquals(new int[] {1000, 1450, 1750, 2100}, AccessTone.FREQUENCIES);
        assertEquals(1000, AccessTone.DEFAULT_LENGTH_MS);
        assertEquals(200, AccessTone.DEFAULT_WAIT_MS);
    }

    @Test public void offByDefaultAndForUnknownValues() {
        assertNull(AccessTone.fromSettings(null, null, null));
        assertNull(AccessTone.fromSettings("0", "1000", "200"));
        assertNull(AccessTone.fromSettings("x", "1000", "200"));
    }

    @Test public void readsTheSettings() {
        AccessTone tone = AccessTone.fromSettings("1750", "2000", "0");
        assertEquals(1750, tone.frequency);
        assertEquals(2000, tone.lengthMs);
        assertEquals(0, tone.waitMs);
        AccessTone defaults = AccessTone.fromSettings("1750", null, "bad");
        assertEquals(1000, defaults.lengthMs);
        assertEquals(200, defaults.waitMs);
    }

    @Test public void samplesAreRampedHalfScaleAtTheGivenFrequency() {
        short[] samples = new AccessTone(1000, 250, 0).samples();
        assertEquals(4000, samples.length);
        assertEquals(0, samples[0]);
        assertEquals(0, samples[samples.length - 1]);
        // A quarter period of 1000 Hz at 16 kHz is the peak, past the 5 ms ramp.
        assertEquals(Short.MAX_VALUE / 2, samples[100 * 16 + 4], 2);
        int peak = 0;
        for (short sample : samples) peak = Math.max(peak, Math.abs(sample));
        assertTrue(peak <= Short.MAX_VALUE / 2 + 1);
        // Inside the ramp the level is below the full level.
        assertTrue(Math.abs(samples[20]) < Short.MAX_VALUE / 4);
    }

    @Test public void onTheDeviceItPlaysAtTwoPercent() {
        short[] quiet = AccessTone.forDevice(new short[] {16383, -16383});
        assertArrayEquals(new short[] {655, -655}, Arrays.copyOf(quiet, 2));
    }
}
