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

import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.data.ChannelMemoryDao;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Changes the stored memories and keeps their order. Each change is one transaction: it happens
 * completely or not at all. Call it off the main thread.
 */
public final class MemoryStore {
    private final AppDatabase database;
    private final ChannelMemoryDao dao;

    public MemoryStore(AppDatabase database) {
        this.database = database;
        this.dao = database.channelMemoryDao();
    }

    /** All memories in their order, those of a group next to each other. */
    public List<ChannelMemory> all() {
        return MemoryOrder.arranged(dao.getAll());
    }

    public void insert(List<ChannelMemory> memories) {
        database.runInTransaction(() -> {
            int next = nextSortOrder();
            for (ChannelMemory memory : memories) {
                memory.sortOrder = next++;
                dao.insertAll(memory);
            }
        });
    }

    /** Stores a changed memory; another group puts it at the end of that group. */
    public void update(ChannelMemory memory) {
        database.runInTransaction(() -> {
            ChannelMemory stored = dao.getById(memory.memoryId);
            if (stored == null) {
                return;
            }
            memory.sortOrder = MemoryOrder.groupOf(stored).equals(MemoryOrder.groupOf(memory))
                ? stored.sortOrder : nextSortOrder();
            dao.update(memory);
        });
    }

    public void delete(List<ChannelMemory> memories) {
        database.runInTransaction(() -> {
            for (ChannelMemory memory : memories) {
                dao.delete(memory);
            }
        });
    }

    /** Puts the memories into the order of {@code ids}; those not named follow in their order. */
    public void reorder(List<Integer> ids) {
        database.runInTransaction(() -> {
            Map<Integer, ChannelMemory> others = new LinkedHashMap<>();
            for (ChannelMemory memory : all()) {
                others.put(memory.memoryId, memory);
            }
            List<ChannelMemory> ordered = new ArrayList<>();
            for (Integer id : ids) {
                ChannelMemory memory = others.remove(id);
                if (memory != null) {
                    ordered.add(memory);
                }
            }
            ordered.addAll(others.values());
            int position = 1;
            for (ChannelMemory memory : ordered) {
                if (memory.sortOrder != position) {
                    memory.sortOrder = position;
                    dao.update(memory);
                }
                position++;
            }
        });
    }

    /** Moves memories to the end of {@code group}; "" for no group. */
    public void move(List<ChannelMemory> memories, String group) {
        database.runInTransaction(() -> {
            for (ChannelMemory memory : memories) {
                memory.group = group;
                update(memory);
            }
        });
    }

    /** A name in use joins the two groups; a blank one changes nothing. */
    public void renameGroup(String group, String newName) {
        database.runInTransaction(() -> {
            String name = newName.trim();
            if (name.isEmpty()) {
                return;
            }
            for (ChannelMemory memory : all()) {
                if (MemoryOrder.groupOf(memory).equals(group)) {
                    memory.group = name;
                    dao.update(memory);
                }
            }
        });
    }

    public void deleteGroup(String group, boolean keepMemories) {
        database.runInTransaction(() -> {
            List<ChannelMemory> members = new ArrayList<>();
            for (ChannelMemory memory : all()) {
                if (MemoryOrder.groupOf(memory).equals(group)) {
                    members.add(memory);
                }
            }
            if (keepMemories) {
                move(members, "");
            } else {
                delete(members);
            }
        });
    }

    /** Adds the new memories of an import and completes those it names. */
    public void apply(RepeaterImport.Preview preview) {
        database.runInTransaction(() -> {
            insert(preview.memories);
            for (ChannelMemory memory : preview.completed) {
                update(memory);
            }
        });
    }

    private int nextSortOrder() {
        int highest = 0;
        for (ChannelMemory memory : dao.getAll()) {
            highest = Math.max(highest, memory.sortOrder);
        }
        return highest + 1;
    }
}
