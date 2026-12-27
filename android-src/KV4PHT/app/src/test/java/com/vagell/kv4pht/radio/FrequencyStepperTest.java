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

import org.junit.Test;

public class FrequencyStepperTest {
    private static String step(String from, int direction, boolean wide) {
        return FrequencyStepper.step(from, direction, wide, 134f, 174f);
    }

    @Test public void stepsOneChannelOfTheBandwidth() {
        assertEquals("145.5250", step("145.5000", 1, true));
        assertEquals("145.4750", step("145.5000", -1, true));
        assertEquals("145.5125", step("145.5000", 1, false));
        assertEquals("145.4875", step("145.5000", -1, false));
    }

    @Test public void offTheRasterStepsToTheNextChannelInThatDirection() {
        assertEquals("145.5250", step("145.5100", 1, true));
        assertEquals("145.5000", step("145.5100", -1, true));
    }

    @Test public void stopsAtTheModuleLimits() {
        assertEquals("174.0000", step("174.0000", 1, true));
        assertEquals("134.0000", step("134.0000", -1, false));
    }

    @Test public void unreadableFrequencyIsLeftAlone() {
        assertEquals("kv4p HT", step("kv4p HT", 1, true));
    }
}
