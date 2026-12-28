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
import com.vagell.kv4pht.radio.AccessTone;
import org.junit.Test;

public class AccessToneChoiceTest {
    @Test public void withoutAMemoryTheSettingsDecide() {
        assertNull(AccessToneChoice.of(null, null, null, null));
        AccessTone tone = AccessToneChoice.of("1750", "2000", "100", null);
        assertEquals(1750, tone.frequency);
        assertEquals(2000, tone.lengthMs);
        assertEquals(100, tone.waitMs);
    }

    @Test public void aMemoryFollowsTheSettingsOrHasItsOwn() {
        ChannelMemory memory = memory("A", "", 1);
        assertEquals(1750, AccessToneChoice.of("1750", null, null, memory).frequency);
        memory.accessToneHz = 0;
        assertNull(AccessToneChoice.of("1750", null, null, memory));
        memory.accessToneHz = 1000;
        memory.accessToneLengthMs = 500;
        AccessTone tone = AccessToneChoice.of(null, "2000", "300", memory);
        assertEquals(1000, tone.frequency);
        assertEquals(500, tone.lengthMs);
        assertEquals(300, tone.waitMs);
    }
}
