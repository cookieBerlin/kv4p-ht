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

import com.vagell.kv4pht.data.ChannelMemory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class MemoryOrderTest {
    private static List<String> names(List<ChannelMemory> memories) {
        List<String> names = new ArrayList<>();
        for (ChannelMemory memory : memories) {
            names.add(memory.name);
        }
        return names;
    }

    private static List<MemoryOrder.Block> blocks() {
        return MemoryOrder.blocks(Arrays.asList(memory("A", "One", 1), memory("B", "One", 2),
            memory("C", "One", 3), memory("D", "Two", 4), memory("E", "Three", 5)));
    }

    @Test public void groupsKeepTheOrderOfTheirFirstMemoryAndLeaveOutNoGroup() {
        List<ChannelMemory> memories = Arrays.asList(memory("A", "Local", 1), memory("B", "", 2),
            memory("C", "Contest", 3), memory("D", null, 4), memory("E", "Local", 5));
        assertEquals(Arrays.asList("Local", "Contest"), MemoryOrder.groups(memories));
    }

    @Test public void theMemoriesOfAGroupStayTogether() {
        List<ChannelMemory> memories = Arrays.asList(memory("A", "Local", 1), memory("B", "", 2),
            memory("C", "Local", 3), memory("D", null, 4));
        assertEquals(Arrays.asList("A", "C", "B", "D"), names(MemoryOrder.arranged(memories)));
        assertEquals(2, MemoryOrder.blocks(memories).size());
        assertEquals("", MemoryOrder.blocks(memories).get(1).name);
    }

    @Test public void movingAGroup() {
        assertEquals(Arrays.asList(5, 1, 2, 3, 4), MemoryOrder.movingGroup(blocks(), 2, 0));
        assertEquals(Arrays.asList(4, 5, 1, 2, 3), MemoryOrder.movingGroup(blocks(), 0, 2));
        assertEquals(Arrays.asList(4, 1, 2, 3, 5), MemoryOrder.movingGroup(blocks(), 0, 1));
        assertEquals(Arrays.asList(1, 2, 3, 4, 5), MemoryOrder.movingGroup(blocks(), 0, -1));
        assertEquals(Arrays.asList(1, 2, 3, 4, 5), MemoryOrder.movingGroup(blocks(), 2, 3));
    }

    @Test public void movingAMemoryStaysInsideItsGroup() {
        assertEquals(Arrays.asList(3, 1, 2, 4, 5), MemoryOrder.movingMemory(blocks(), "One", 2, 0));
        assertEquals(Arrays.asList(1, 2, 3, 4, 5), MemoryOrder.movingMemory(blocks(), "Two", 0, 1));
    }
}
