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

import com.vagell.kv4pht.data.ChannelMemory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The order of the memories and their groups; a group stands where its first memory is. */
public final class MemoryOrder {
    private MemoryOrder() {
    }

    /** A group and its memories; an empty name stands for the memories without a group. */
    public static final class Block {
        public final String name;
        public final List<ChannelMemory> memories = new ArrayList<>();

        Block(String name) {
            this.name = name;
        }
    }

    public static String groupOf(ChannelMemory memory) {
        return memory.group == null ? "" : memory.group;
    }

    public static List<Block> blocks(List<ChannelMemory> memories) {
        Map<String, Block> blocks = new LinkedHashMap<>();
        for (ChannelMemory memory : memories) {
            blocks.computeIfAbsent(groupOf(memory), Block::new).memories.add(memory);
        }
        return new ArrayList<>(blocks.values());
    }

    /** The memories with those of a group next to each other. */
    public static List<ChannelMemory> arranged(List<ChannelMemory> memories) {
        List<ChannelMemory> arranged = new ArrayList<>();
        for (Block block : blocks(memories)) {
            arranged.addAll(block.memories);
        }
        return arranged;
    }

    /** The group names, in the order of their memories. */
    public static List<String> groups(List<ChannelMemory> memories) {
        List<String> groups = new ArrayList<>();
        for (Block block : blocks(memories)) {
            if (!block.name.trim().isEmpty()) {
                groups.add(block.name);
            }
        }
        return groups;
    }

    /** The ids of all memories with the group at {@code from} moved to the place {@code to}. */
    public static List<Integer> movingGroup(List<Block> blocks, int from, int to) {
        List<Integer> ids = new ArrayList<>();
        for (Block block : moved(blocks, from, to)) {
            addIds(ids, block.memories);
        }
        return ids;
    }

    /** The ids of all memories with one moved inside the group {@code name}. */
    public static List<Integer> movingMemory(List<Block> blocks, String name, int from, int to) {
        List<Integer> ids = new ArrayList<>();
        for (Block block : blocks) {
            addIds(ids, block.name.equals(name) ? moved(block.memories, from, to) : block.memories);
        }
        return ids;
    }

    /** A copy with one element moved; a place outside the list leaves it as it is. */
    private static <T> List<T> moved(List<T> list, int from, int to) {
        List<T> moved = new ArrayList<>(list);
        if (from >= 0 && from < list.size() && to >= 0 && to < list.size()) {
            moved.add(to, moved.remove(from));
        }
        return moved;
    }

    private static void addIds(List<Integer> ids, List<ChannelMemory> memories) {
        for (ChannelMemory memory : memories) {
            ids.add(memory.memoryId);
        }
    }
}
