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

import com.vagell.kv4pht.radio.VfoState.Slot;
import org.junit.Test;

public class VfoStateTest {
    @Test public void startsOnAWithTheModuleDefault() {
        VfoState vfo = new VfoState();
        vfo.restore(null, null, null);
        assertEquals(Slot.A, vfo.active());
        assertEquals("144.0000", vfo.frequency(Slot.A, 134f, 174f));
        assertEquals("435.0000", vfo.frequency(Slot.B, 400f, 480f));
    }

    @Test public void restoresBothFrequenciesAndTheActiveOne() {
        VfoState vfo = new VfoState();
        vfo.restore("145.5000", "145.6000", "B");
        assertEquals(Slot.B, vfo.active());
        assertEquals("145.5000", vfo.frequency(Slot.A, 134f, 174f));
        assertEquals("145.6000", vfo.frequency(Slot.B, 134f, 174f));
    }

    @Test public void tuningChangesTheActiveVfoOnly() {
        VfoState vfo = new VfoState();
        vfo.restore("145.5000", "145.6000", "A");
        vfo.select(Slot.B);
        vfo.tuned("145.7000");
        assertEquals("145.5000", vfo.frequency(Slot.A, 134f, 174f));
        assertEquals("145.7000", vfo.frequency(Slot.B, 134f, 174f));
    }

    @Test public void frequencyOfTheOtherBandFallsBackToTheDefault() {
        VfoState vfo = new VfoState();
        vfo.restore("145.5000", "garbage", "A");
        assertEquals("435.0000", vfo.frequency(Slot.A, 400f, 480f));
        assertEquals("144.0000", vfo.frequency(Slot.B, 134f, 174f));
    }

    /** The radio may report its frequency before the stored settings are read. */
    @Test public void frequencyReportedBeforeRestoringGoesToTheStoredActiveVfo() {
        VfoState vfo = new VfoState();
        vfo.tuned("145.7000");
        vfo.restore("145.5000", "145.6000", "B");
        assertEquals("145.5000", vfo.frequency(Slot.A, 134f, 174f));
        assertEquals("145.7000", vfo.frequency(Slot.B, 134f, 174f));
    }

    @Test public void restoringAgainChangesNothing() {
        VfoState vfo = new VfoState();
        vfo.restore("145.5000", null, "A");
        vfo.tuned("145.7000");
        vfo.restore("145.5000", null, "B");
        assertEquals(Slot.A, vfo.active());
        assertEquals("145.7000", vfo.frequency(Slot.A, 134f, 174f));
    }
}
