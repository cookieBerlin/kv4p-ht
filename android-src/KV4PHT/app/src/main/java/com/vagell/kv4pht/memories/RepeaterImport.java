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

import androidx.annotation.Nullable;

import com.vagell.kv4pht.data.ChannelMemory;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the imports of repeater lists share; the same rules as in the Apple app (ADR-0065). */
public final class RepeaterImport {
    private RepeaterImport() {
    }

    /** The access tone an import gives its new repeaters. */
    public static final class Tone {
        /** What German repeaters mostly take. */
        public static final Tone STANDARD = new Tone(1750, 3000);

        public final int hz;
        public final int lengthMs;

        public Tone(int hz, int lengthMs) {
            this.hz = hz;
            this.lengthMs = lengthMs;
        }
    }

    /** The FM entries of a file as memories, and how many have another mode. */
    public static final class Entries {
        public final List<ChannelMemory> memories;
        public final int otherModes;

        Entries(List<ChannelMemory> memories, int otherModes) {
            this.memories = memories;
            this.otherModes = otherModes;
        }
    }

    /** What importing a list would do. */
    public static final class Preview {
        /** The new memories. */
        public final List<ChannelMemory> memories = new ArrayList<>();
        /** Memories the group has, with what they lacked from the list. */
        public final List<ChannelMemory> completed = new ArrayList<>();
        /** Entries outside 2 m and 70 cm, which no module receives. */
        public int outOfRange;
        /** Entries the group already has, or that the file lists twice. */
        public int duplicates;
        public int otherModes;

        public int beacons() {
            int beacons = 0;
            for (ChannelMemory memory : memories) {
                if (ChannelMemory.KIND_BEACON.equals(memory.kind)) {
                    beacons++;
                }
            }
            return beacons;
        }

        public int repeaters() {
            return memories.size() - beacons();
        }

        public boolean isEmpty() {
            return memories.isEmpty() && completed.isEmpty();
        }
    }

    /** The text of a file in UTF-8 or, failing that, Windows-1252, without a byte order mark. */
    public static String text(byte[] data) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            // Unassigned bytes become the replacement character.
            text = new String(data, Charset.forName("windows-1252"));
        }
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    /**
     * The new memories of {@code group} among {@code entries} within 2 m and 70 cm, and those it
     * has that the entries complete: a memory counts as present if the group has one with the same
     * name and frequency. New repeaters get {@code tone}.
     */
    static Preview preview(Entries entries, String group, List<ChannelMemory> existing,
                           @Nullable Tone tone) {
        Preview preview = new Preview();
        preview.otherModes = entries.otherModes;
        Map<String, ChannelMemory> present = new HashMap<>();
        for (ChannelMemory memory : existing) {
            if (MemoryOrder.groupOf(memory).equals(group)) {
                present.putIfAbsent(key(memory), memory);
            }
        }
        for (ChannelMemory entry : entries.memories) {
            if (!ModuleBands.isInABand(Float.parseFloat(entry.frequency))) {
                preview.outOfRange++;
                continue;
            }
            String key = key(entry);
            ChannelMemory memory = present.get(key);
            if (memory == null) {
                if (tone != null && ChannelMemory.KIND_REPEATER.equals(entry.kind)) {
                    entry.accessToneHz = tone.hz;
                    entry.accessToneLengthMs = tone.lengthMs;
                }
                preview.memories.add(entry);
                present.put(key, entry);
                continue;
            }
            ChannelMemory completed = completed(memory, entry);
            if (completed == null) {
                preview.duplicates++;
            } else {
                preview.completed.add(completed);
                present.put(key, completed);
            }
        }
        return preview;
    }

    private static String key(ChannelMemory memory) {
        String frequency = memory.frequency;
        try {
            frequency = MemoryRules.format(Float.parseFloat(frequency));
        } catch (NumberFormatException | NullPointerException e) {
            // Compared as stored.
        }
        return memory.name + '|' + frequency;
    }

    /**
     * A copy of the memory with what it lacks from the entry: a comment, and a position if it has
     * none or half of one. What the user set stays. Null if it lacks nothing.
     */
    @Nullable
    private static ChannelMemory completed(ChannelMemory memory, ChannelMemory entry) {
        boolean comment = memory.comment.isEmpty() && !entry.comment.isEmpty();
        boolean position = (memory.latitude == null || memory.longitude == null)
            && entry.latitude != null && entry.longitude != null;
        if (!comment && !position) {
            return null;
        }
        ChannelMemory completed = copy(memory);
        if (comment) {
            completed.comment = entry.comment;
        }
        if (position) {
            completed.latitude = entry.latitude;
            completed.longitude = entry.longitude;
        }
        return completed;
    }

    private static ChannelMemory copy(ChannelMemory memory) {
        ChannelMemory copy = new ChannelMemory();
        copy.memoryId = memory.memoryId;
        copy.name = memory.name;
        copy.frequency = memory.frequency;
        copy.offset = memory.offset;
        copy.offsetKhz = memory.offsetKhz;
        copy.txTone = memory.txTone;
        copy.rxTone = memory.rxTone;
        copy.group = memory.group;
        copy.skipDuringScan = memory.skipDuringScan;
        copy.kind = memory.kind;
        copy.comment = memory.comment;
        copy.latitude = memory.latitude;
        copy.longitude = memory.longitude;
        copy.accessToneHz = memory.accessToneHz;
        copy.accessToneLengthMs = memory.accessToneLengthMs;
        copy.sortOrder = memory.sortOrder;
        return copy;
    }

    /** A new memory of {@code group} without tones, as the imports start from. */
    static ChannelMemory entry(String name, String group, float frequency) {
        ChannelMemory memory = new ChannelMemory();
        memory.name = name;
        memory.group = group;
        memory.frequency = MemoryRules.format(frequency);
        memory.txTone = "None";
        memory.rxTone = "None";
        memory.kind = ChannelMemory.KIND_REPEATER;
        return memory;
    }

    /** The records of a CSV file; line breaks inside quotes stay in the record. */
    static List<String> records(String text) {
        String normalized = text.replace("\r\n", "\n").replace("\r", "");
        List<String> records = new ArrayList<>();
        StringBuilder record = new StringBuilder();
        boolean insideQuotes = false;
        for (int i = 0; i < normalized.length(); i++) {
            char character = normalized.charAt(i);
            if (character == '"') {
                insideQuotes = !insideQuotes;
            }
            if (character == '\n' && !insideQuotes) {
                addRecord(records, record.toString());
                record.setLength(0);
            } else {
                record.append(character);
            }
        }
        addRecord(records, record.toString());
        return records;
    }

    private static void addRecord(List<String> records, String record) {
        if (!record.trim().isEmpty()) {
            records.add(record);
        }
    }

    /** The columns of a record: a separator inside quotes does not separate; quotes are dropped. */
    static List<String> columns(String record, char separator) {
        List<String> columns = new ArrayList<>();
        StringBuilder column = new StringBuilder();
        boolean insideQuotes = false;
        for (int i = 0; i < record.length(); i++) {
            char character = record.charAt(i);
            if (character == '"') {
                insideQuotes = !insideQuotes;
            } else if (character == separator && !insideQuotes) {
                columns.add(column.toString().trim());
                column.setLength(0);
            } else {
                column.append(character);
            }
        }
        columns.add(column.toString().trim());
        return columns;
    }
}
