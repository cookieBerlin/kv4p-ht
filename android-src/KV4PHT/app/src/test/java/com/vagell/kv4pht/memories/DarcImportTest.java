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
import static org.junit.Assert.assertTrue;

import com.vagell.kv4pht.data.ChannelMemory;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import org.junit.Test;

/** The CSV export of the DARC repeater lists, with placeholder data; the cases of the Apple app. */
public class DarcImportTest {
    static final String LIST = "Call;QRG;Input;Locator;Info;Breite;Länge;CTCSS;Mode/Node;Entfernung zu AA00AA\r\n"
        + "N0CALL;145,600;145,000;AA00AA;Example repeater;12°30'N;45°15'W;88,5Hz;;12,3\r\n"
        + "N1CALL;439,1625;431,5625;AA00AA;;12°00'S;045°30'E;;FM;1,0\r\n"
        + "N2CALL;144,480;Beacon;AA00AA;Example beacon;1°06'N;2°12'E;;;2,0\r\n"
        + "N3CALL;145,500;;AA00AA;;;;;;\r\n"
        + "N4CALL;145,7375;145,1375;AA00AA;;;;;DMR;\r\n"
        + "N5CALL;145,650;146.250;AA00AA;;;;67,0Hz;FM/DMR;\r\n"
        + "N6CALL;145,675;145;AA00AA;;;;;C4FM;\r\n"
        + "N7CALL;1296,900;Beacon;AA00AA;;;;;;\r\n"
        + "N8CALL;bad;145,000;AA00AA;;;;;;\r\n"
        + "N9CALL;145\r\n"
        + "N10CALL;145,525;145,525\r\n"
        + "\r\n";

    private static <T> List<T> map(List<ChannelMemory> memories, Function<ChannelMemory, T> value) {
        List<T> values = new ArrayList<>();
        for (ChannelMemory m : memories) {
            values.add(value.apply(m));
        }
        return values;
    }

    @Test public void repeatersAndBeaconsWithEverythingTheyCarry() {
        RepeaterImport.Entries parsed = DarcImport.entries(LIST, "Local");
        List<ChannelMemory> memories = parsed.memories;
        assertEquals(Arrays.asList("N0CALL", "N1CALL", "N2CALL", "N3CALL", "N5CALL", "N7CALL", "N10CALL"),
            map(memories, m -> m.name));
        assertEquals(2, parsed.otherModes);
        assertEquals(Arrays.asList("145.6000", "439.1625", "144.4800", "145.5000", "145.6500", "1296.9000",
            "145.5250"), map(memories, m -> m.frequency));
        assertEquals(Arrays.asList("repeater", "repeater", "beacon", "repeater", "repeater", "beacon", "repeater"),
            map(memories, m -> m.kind));
        assertEquals(Arrays.asList(1, 1, 0, 0, 2, 0, 0), map(memories, m -> m.offset));
        assertEquals(Arrays.asList(600, 7600, 0, 0, 600, 0, 0), map(memories, m -> m.offsetKhz));
        assertEquals(Arrays.asList("88.5", "None", "None", "None", "67", "None", "None"),
            map(memories, m -> m.txTone));
        assertEquals(Arrays.asList("Example repeater", "", "Example beacon", "", "", "", ""),
            map(memories, m -> m.comment));
        assertEquals(Arrays.asList(12.5, -12.0, 1 + 6 / 60.0, null, null, null, null),
            map(memories, m -> m.latitude));
        assertEquals(Arrays.asList(-45.25, 45.5, 2 + 12 / 60.0, null, null, null, null),
            map(memories, m -> m.longitude));
        assertTrue(memories.stream().allMatch(m -> "Local".equals(m.group) && "None".equals(m.rxTone)
            && m.memoryId == 0));
    }

    @Test public void thePreviewLeavesOutOtherModesOtherBandsAndWhatTheGroupHas() {
        ChannelMemory present = memory("N3CALL", "Local", 3);
        present.frequency = "145.5000";
        RepeaterImport.Preview preview = DarcImport.preview(LIST, "Local", Collections.singletonList(present), null);
        assertEquals(Arrays.asList("N0CALL", "N1CALL", "N2CALL", "N5CALL", "N10CALL"),
            map(preview.memories, m -> m.name));
        assertTrue(preview.completed.isEmpty());
        assertEquals(2, preview.otherModes);
        assertEquals(1, preview.outOfRange);
        assertEquals(1, preview.duplicates);
        assertEquals(4, preview.repeaters());
        assertEquals(1, preview.beacons());
    }

    @Test public void aMemoryTheGroupHasGetsOnlyWhatItLacks() {
        ChannelMemory partial = memory("N0CALL", "Local", 7);
        partial.frequency = "145.6000";
        partial.comment = "Mine";
        partial.latitude = 12.5;
        ChannelMemory bare = memory("N2CALL", "Local", 8);
        bare.frequency = "144.4800";
        bare.txTone = "100";
        RepeaterImport.Preview preview = DarcImport.preview(LIST, "Local", Arrays.asList(partial, bare), null);
        assertEquals(Arrays.asList("N1CALL", "N3CALL", "N5CALL", "N10CALL"), map(preview.memories, m -> m.name));
        assertEquals(Arrays.asList(7, 8), map(preview.completed, m -> m.memoryId));
        assertEquals("Mine", preview.completed.get(0).comment);
        assertEquals(-45.25, preview.completed.get(0).longitude, 0);
        assertEquals("Example beacon", preview.completed.get(1).comment);
        assertEquals("100", preview.completed.get(1).txTone);
        assertEquals(1 + 6 / 60.0, preview.completed.get(1).latitude, 0);
        assertEquals(0, preview.duplicates);
        assertNull("the stored memory is not touched", partial.longitude);
    }

    @Test public void newRepeatersMayGetAnAccessToneBeaconsNot() {
        ChannelMemory present = memory("N3CALL", "Local", 1);
        present.frequency = "145.5000";
        RepeaterImport.Preview preview = DarcImport.preview(LIST, "Local", Arrays.asList(present, present),
            new RepeaterImport.Tone(1750, 3000));
        for (ChannelMemory m : preview.memories) {
            boolean repeater = ChannelMemory.KIND_REPEATER.equals(m.kind);
            assertEquals(repeater ? Integer.valueOf(1750) : null, m.accessToneHz);
            assertEquals(repeater ? Integer.valueOf(3000) : null, m.accessToneLengthMs);
        }
        assertEquals(1750, RepeaterImport.Tone.STANDARD.hz);
        assertEquals(3000, RepeaterImport.Tone.STANDARD.lengthMs);
    }

    @Test public void aFileThatIsNoDarcListIsRefused() {
        assertNull(DarcImport.entries("Freq,Input,Offset,Tone,Location\n146.52", ""));
        assertTrue(DarcImport.entries("", "").memories.isEmpty());
        assertEquals(1, DarcImport.entries("Call;QRG;Input\nN0CALL;145,600;145,000", "").memories.get(0).offset);
        assertNull(DarcImport.preview("Name;QRG", "", Collections.emptyList(), null));
    }

    @Test public void theColumnsAreFoundByTheirPlace() {
        ChannelMemory m = DarcImport.entries("Call;QRG;Input;Locator;Info;Breite;L\u0444nge;CTCSS;Mode/Node\n"
            + "N0CALL;145,600;145,000;AA00AA;;12°30'N;45°15'W;;;\n", "").memories.get(0);
        assertEquals(12.5, m.latitude, 0);
        assertEquals(-45.25, m.longitude, 0);
    }

    @Test public void degreesAndMinutesBecomeDecimalDegrees() {
        assertEquals(52 + 31 / 60.0, DarcImport.degrees("52°31'N"), 1e-9);
        assertEquals(13 + 24 / 60.0 + 30 / 3600.0, DarcImport.degrees("13°24'30\"E"), 1e-9);
        assertEquals(13 + 24 / 60.0, DarcImport.degrees("13°24'O"), 1e-9);
        assertEquals(-1.5, DarcImport.degrees("1°30'W"), 1e-9);
        assertEquals(12.5, DarcImport.degrees("12,5"), 0);
        assertEquals(-12.5, DarcImport.degrees("-12.5"), 0);
        assertNull(DarcImport.degrees(""));
        assertNull(DarcImport.degrees("north"));
        assertNull(DarcImport.degrees("1°2'3\"4'N"));
    }

    @Test public void aFileIsReadAsUtf8OrElseWindows1252WithoutByteOrderMark() {
        byte[] utf8 = "Call;Länge\n".getBytes(StandardCharsets.UTF_8);
        assertEquals("Call;Länge\n", RepeaterImport.text(utf8));
        byte[] marked = new byte[utf8.length + 3];
        marked[0] = (byte) 0xEF;
        marked[1] = (byte) 0xBB;
        marked[2] = (byte) 0xBF;
        System.arraycopy(utf8, 0, marked, 3, utf8.length);
        assertEquals("Call;Länge\n", RepeaterImport.text(marked));
        assertEquals("Call;Länge\n", RepeaterImport.text("Call;Länge\n".getBytes(Charset.forName("windows-1252"))));
        assertEquals("A\uFFFDä", RepeaterImport.text(new byte[] {0x41, (byte) 0x81, (byte) 0xE4}));
        byte[] list = LIST.getBytes(Charset.forName("windows-1252"));
        assertEquals(7, DarcImport.entries(RepeaterImport.text(list), "").memories.size());
    }
}
