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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.vagell.kv4pht.data.ChannelMemory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import org.junit.Test;

/** The cases of the Apple app, with placeholder data. */
public class RepeaterBookImportTest {
    private static final String US = "Freq,Input,Offset,Tone,Location,State,County,Call,Use,Miles,Bearing,Degrees\r\n"
        + "146.94000,146.34000,-0.6,100.0,\"Example City, North\",XX,Example,N0CALL,OPEN,3.2,N,10\r\n"
        + "147.12000,147.72000,+0.6,,Sample Town,XX,Sample,N1CALL,OPEN,5.0,E,90\r\n"
        + "146.52000,146.52000,0,123,\"Line\nBreak\",XX,Sample,N2CALL,OPEN,7.1,S,180\r\n"
        + "442.10000,447.10000,+5,88.5,Far Away,XX,Far,N3CALL,OPEN,9,W,270\r\n"
        + "146.70000,short\r\n\r\n";

    private static final String INTERNATIONAL =
        "Output Freq,Input Freq,Offset,Uplink Tone,Downlink Tone,Call,Location,Region,Country,Use,Modes\n"
        + "145.6000,145.0000,-0.6000,71.9,,N0CALL,Example Village,Region,XX,OPEN,FM\n"
        + "145.5000,145.5000,0,,,N1CALL,Other Place,Region,XX,OPEN,FM\n"
        + "bad,145.0,-0.6,77,,N2CALL,Nowhere,Region,XX,OPEN,FM\n"
        + "145.2000,145.2000,n/a,,,N3CALL,Unknown Offset,Region,XX,OPEN,FM\n";

    private static <T> List<T> map(List<ChannelMemory> memories, Function<ChannelMemory, T> value) {
        List<T> values = new ArrayList<>();
        for (ChannelMemory m : memories) {
            values.add(value.apply(m));
        }
        return values;
    }

    @Test public void usFormat() {
        List<ChannelMemory> memories = RepeaterBookImport.entries(US, "Local").memories;
        assertEquals(Arrays.asList("N0CALL • Example City, North", "N1CALL • Sample Town", "N2CALL • Line Break",
            "N3CALL • Far Away"), map(memories, m -> m.name));
        assertEquals(Arrays.asList("146.9400", "147.1200", "146.5200", "442.1000"), map(memories, m -> m.frequency));
        assertEquals(Arrays.asList(1, 2, 0, 2), map(memories, m -> m.offset));
        assertEquals(Arrays.asList(600, 600, 0, 5000), map(memories, m -> m.offsetKhz));
        assertEquals(Arrays.asList("100", "None", "123", "88.5"), map(memories, m -> m.txTone));
        assertTrue(memories.stream().allMatch(m -> "None".equals(m.rxTone) && "Local".equals(m.group)
            && ChannelMemory.KIND_REPEATER.equals(m.kind) && m.comment.isEmpty() && m.latitude == null));
    }

    @Test public void internationalFormat() {
        RepeaterImport.Preview preview = RepeaterBookImport.preview(INTERNATIONAL, "", Collections.emptyList());
        assertEquals(Arrays.asList("N0CALL • Example Village", "N1CALL • Other Place", "N3CALL • Unknown Offset"),
            map(preview.memories, m -> m.name));
        assertEquals(Arrays.asList(1, 0, 0), map(preview.memories, m -> m.offset));
        assertEquals("71.9", preview.memories.get(0).txTone);
        // The row without a number for a frequency is outside every band.
        assertEquals(1, preview.outOfRange);
    }

    @Test public void anUnknownFileIsRefusedAnEmptyOneHasNothing() {
        assertNull(RepeaterBookImport.entries("Name,Frequency\nA,146.52", ""));
        assertTrue(RepeaterBookImport.entries("", "").memories.isEmpty());
    }
}
