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

package com.vagell.kv4pht.memories;

import static com.vagell.kv4pht.memories.Fixtures.memory;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.vagell.kv4pht.data.ChannelMemory;
import org.junit.Test;

public class MemoryRulesTest {
    private static MemoryRules.Problem problem(String name, String frequency, int offset, String khz,
                                               Double latitude, Double longitude) {
        return MemoryRules.problem(name, frequency, offset, khz, latitude, longitude);
    }

    @Test public void frequenciesOfBothBandsAreNormalisedNotClamped() {
        assertEquals("145.5000", MemoryRules.frequency("145,5"));
        assertEquals("146.7000", MemoryRules.frequency("1467"));
        assertEquals("439.1625", MemoryRules.frequency("439.1625"));
        assertNull(MemoryRules.frequency("200"));
        assertNull(MemoryRules.frequency("abc"));
        assertNull(MemoryRules.frequency(""));
        assertNull(MemoryRules.frequency("NaN"));
    }

    @Test public void findsWhatKeepsAMemoryFromBeingSaved() {
        int none = ChannelMemory.OFFSET_NONE;
        int up = ChannelMemory.OFFSET_UP;
        assertNull(problem("A", "145.5", none, "", null, null));
        assertEquals(MemoryRules.Problem.NAME, problem(" ", "145.5", none, "", null, null));
        assertEquals(MemoryRules.Problem.FREQUENCY, problem("A", "x", none, "", null, null));
        assertEquals(MemoryRules.Problem.OFFSET, problem("A", "145.5", up, "", null, null));
        assertEquals(MemoryRules.Problem.OFFSET, problem("A", "145.5", up, "600000", null, null));
        assertNull(problem("A", "145.5", up, "600", 1.0, 2.0));
        assertEquals(MemoryRules.Problem.POSITION_PAIR, problem("A", "145.5", none, "", 1.0, null));
        assertEquals(MemoryRules.Problem.LATITUDE, problem("A", "145.5", none, "", 91.0, 0.0));
        assertEquals(MemoryRules.Problem.LATITUDE, problem("A", "145.5", none, "", Double.NaN, 0.0));
        assertEquals(MemoryRules.Problem.LONGITUDE, problem("A", "145.5", none, "", 0.0, -181.0));
    }

    @Test public void transmitFrequencyFollowsTheOffset() {
        ChannelMemory memory = memory("A", "", 1);
        assertEquals(145.0f, MemoryRules.transmitFrequency(memory), 0.0001f);
        memory.offset = ChannelMemory.OFFSET_DOWN;
        memory.offsetKhz = 600;
        assertEquals(144.4f, MemoryRules.transmitFrequency(memory), 0.0001f);
        memory.offset = ChannelMemory.OFFSET_UP;
        assertEquals(145.6f, MemoryRules.transmitFrequency(memory), 0.0001f);
    }

    @Test public void aModuleReceivesItsRangeOnly() {
        ChannelMemory memory = memory("A", "", 1);
        assertEquals(true, MemoryRules.isReceivable(memory, 134, 174));
        assertEquals(false, MemoryRules.isReceivable(memory, 400, 480));
        memory.frequency = "?";
        assertEquals(true, MemoryRules.isReceivable(memory, 400, 480));
    }

    @Test public void anImportedCrossBandOffsetCanBeSavedAgain() {
        assertEquals(294000, MemoryRules.offsetKhz("294000"));
        assertNull(MemoryRules.problem("Cross band", "439.0000", ChannelMemory.OFFSET_DOWN, "294000", null, null));
    }
}
