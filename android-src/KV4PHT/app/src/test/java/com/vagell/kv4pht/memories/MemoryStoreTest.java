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
import static org.junit.Assert.fail;

import android.database.sqlite.SQLiteException;

import androidx.room.Room;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.ChannelMemory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MemoryStoreTest {
    private AppDatabase database;
    private MemoryStore store;

    @Before public void open() {
        database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase.class)
            .allowMainThreadQueries().build();
        store = new MemoryStore(database);
    }

    @After public void close() {
        database.close();
    }

    private List<String> names() {
        List<String> names = new ArrayList<>();
        for (ChannelMemory memory : store.all()) {
            names.add(memory.name);
        }
        return names;
    }

    private void insert(String... nameAndGroup) {
        List<ChannelMemory> memories = new ArrayList<>();
        for (String entry : nameAndGroup) {
            String[] parts = entry.split(":", -1);
            memories.add(memory(parts[0], parts[1], 0));
        }
        store.insert(memories);
    }

    private ChannelMemory find(String name) {
        return store.all().stream().filter(m -> m.name.equals(name)).findFirst().get();
    }

    @Test public void reorderingIsStoredAndMemoriesNotNamedFollow() {
        insert("A:", "B:", "C:");
        store.reorder(Arrays.asList(find("C").memoryId, find("A").memoryId, 99));
        assertEquals(Arrays.asList("C", "A", "B"), names());
    }

    @Test public void aNewMemoryGoesToTheEndOfItsGroup() {
        insert("A:One", "B:Two", "C:One");
        store.reorder(Arrays.asList(find("C").memoryId, find("A").memoryId, find("B").memoryId));
        insert("D:One");
        assertEquals(Arrays.asList("C", "A", "D", "B"), names());
    }

    @Test public void anotherGroupPutsAMemoryAtItsEndOtherChangesKeepItsPlace() {
        insert("A:One", "B:One", "C:Two", "D:Two");
        ChannelMemory a = find("A");
        a.name = "Renamed";
        store.update(a);
        assertEquals(Arrays.asList("Renamed", "B", "C", "D"), names());
        a.group = "Two";
        store.update(a);
        assertEquals(Arrays.asList("B", "C", "D", "Renamed"), names());
    }

    @Test public void renamingKeepsThePlaceAndANameInUseJoinsTheGroups() {
        insert("A:One", "B:Two", "C:Three");
        store.renameGroup("One", "First");
        assertEquals(Arrays.asList("A", "B", "C"), names());
        store.renameGroup("Three", " First ");
        assertEquals(Arrays.asList("A", "C", "B"), names());
        store.renameGroup("First", "  ");
        assertEquals(Arrays.asList("A", "C", "B"), names());
    }

    @Test public void deletingAGroupKeepsOrDeletesItsMemories() {
        insert("A:One", "B:Two", "C:One", "D:Two");
        store.deleteGroup("One", true);
        assertEquals(Arrays.asList("B", "D", "A", "C"), names());
        assertEquals("", find("A").group);
        store.deleteGroup("Two", false);
        assertEquals(Arrays.asList("A", "C"), names());
    }

    @Test public void movingAndDeletingSeveral() {
        insert("A:One", "B:One", "C:Two");
        store.move(Arrays.asList(find("A"), find("B")), "Two");
        assertEquals(Arrays.asList("C", "A", "B"), names());
        store.delete(Arrays.asList(find("A"), find("C")));
        assertEquals(Arrays.asList("B"), names());
    }

    /** Makes the database refuse one step of a change. */
    private void refuse(String event, String row) {
        database.getOpenHelper().getWritableDatabase().execSQL("CREATE TRIGGER refuse_" + event
            + " BEFORE " + event + " ON channel_memories WHEN " + row + ".name = 'boom'"
            + " BEGIN SELECT RAISE(ABORT, 'refused'); END");
    }

    private void assertRefused(Runnable action) {
        try {
            action.run();
            fail("Not refused");
        } catch (SQLiteException expected) {
            // The change did not happen.
        }
    }

    @Test public void aFailedInsertAddsNothing() {
        refuse("INSERT", "NEW");
        assertRefused(() -> insert("A:", "boom:"));
        assertEquals(Collections.emptyList(), names());
    }

    @Test public void aFailedDeleteRemovesNothing() {
        insert("A:G", "boom:G");
        refuse("DELETE", "OLD");
        assertRefused(() -> store.deleteGroup("G", false));
        assertEquals(Arrays.asList("A", "boom"), names());
    }

    @Test public void aFailedMoveOrRenameChangesNothing() {
        insert("A:G", "boom:G");
        refuse("UPDATE", "NEW");
        assertRefused(() -> store.move(store.all(), "H"));
        assertRefused(() -> store.renameGroup("G", "H"));
        assertRefused(() -> store.deleteGroup("G", true));
        assertEquals("G", find("A").group);
    }

    @Test public void aFailedReorderKeepsTheOrder() {
        insert("boom:", "B:", "C:");
        refuse("UPDATE", "NEW");
        assertRefused(() -> store.reorder(Arrays.asList(find("C").memoryId, find("B").memoryId)));
        assertEquals(Arrays.asList("boom", "B", "C"), names());
    }

    @Test public void aFailedImportChangesNothing() {
        insert("boom:");
        refuse("UPDATE", "NEW");
        RepeaterImport.Preview preview = new RepeaterImport.Preview();
        preview.memories.add(memory("New", "", 0));
        preview.completed.add(find("boom"));
        assertRefused(() -> store.apply(preview));
        assertEquals(Arrays.asList("boom"), names());
    }
}
