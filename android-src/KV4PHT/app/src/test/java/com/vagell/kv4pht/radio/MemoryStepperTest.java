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
import static org.junit.Assert.assertNull;

import com.vagell.kv4pht.data.ChannelMemory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class MemoryStepperTest {
    private static ChannelMemory memory(int id, String frequency) {
        ChannelMemory memory = new ChannelMemory();
        memory.memoryId = id;
        memory.frequency = frequency;
        return memory;
    }

    private final List<ChannelMemory> shown = Arrays.asList(
        memory(1, "145.5000"), memory(2, "439.0000"), memory(3, "145.6000"), memory(4, "145.7000"));

    private Integer next(int current, int direction) {
        ChannelMemory memory = MemoryStepper.neighbour(shown, current, direction, 134f, 174f);
        return memory == null ? null : memory.memoryId;
    }

    @Test public void stepsOverMemoriesTheModuleCannotReceive() {
        assertEquals(Integer.valueOf(3), next(1, 1));
        assertEquals(Integer.valueOf(1), next(3, -1));
    }

    @Test public void wrapsAround() {
        assertEquals(Integer.valueOf(1), next(4, 1));
        assertEquals(Integer.valueOf(4), next(1, -1));
    }

    @Test public void fromOutsideTheShownGroupStartsAtAnEnd() {
        assertEquals(Integer.valueOf(1), next(99, 1));
        assertEquals(Integer.valueOf(4), next(99, -1));
    }

    @Test public void nothingToStepTo() {
        assertNull(MemoryStepper.neighbour(new ArrayList<>(), 1, 1, 134f, 174f));
    }
}
