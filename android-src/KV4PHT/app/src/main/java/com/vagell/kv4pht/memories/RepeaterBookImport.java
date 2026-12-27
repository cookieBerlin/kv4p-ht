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
import com.vagell.kv4pht.ui.ToneHelper;

import java.util.ArrayList;
import java.util.List;

/** Turns the CSV export of RepeaterBook, in its US or international format, into memories. */
public final class RepeaterBookImport {
    private static final String US_HEADER = "Freq,Input,Offset,Tone,Location";
    private static final String INTERNATIONAL_HEADER = "Output Freq,Input Freq,Offset,Uplink Tone";

    private RepeaterBookImport() {
    }

    /** What importing the file into {@code group} would do; null if it is not such an export. */
    @Nullable
    public static RepeaterImport.Preview preview(String text, String group, List<ChannelMemory> existing) {
        RepeaterImport.Entries entries = entries(text, group);
        return entries == null ? null : RepeaterImport.preview(entries, group, existing, null);
    }

    /** The repeaters as memories of {@code group}; null if the file is not such an export. */
    @Nullable
    public static RepeaterImport.Entries entries(String text, String group) {
        List<String> records = RepeaterImport.records(text);
        List<ChannelMemory> memories = new ArrayList<>();
        if (records.isEmpty()) {
            return new RepeaterImport.Entries(memories, 0);
        }
        boolean us = records.get(0).startsWith(US_HEADER);
        if (!us && !records.get(0).startsWith(INTERNATIONAL_HEADER)) {
            return null;
        }
        for (String record : records.subList(1, records.size())) {
            List<String> columns = RepeaterImport.columns(record, ',');
            if (columns.size() < (us ? 12 : 11)) {
                continue;
            }
            String call = columns.get(us ? 7 : 5);
            String location = columns.get(us ? 4 : 6).replace('\n', ' ');
            ChannelMemory memory = RepeaterImport.entry(call + " • " + location, group,
                (float) number(columns.get(0)));
            double offset = number(columns.get(2));
            memory.offset = offset < 0 ? ChannelMemory.OFFSET_DOWN
                : offset > 0 ? ChannelMemory.OFFSET_UP : ChannelMemory.OFFSET_NONE;
            memory.offsetKhz = Math.abs((int) Math.round(offset * 1000));
            memory.txTone = ToneHelper.normalizeTone(columns.get(3));
            memories.add(memory);
        }
        return new RepeaterImport.Entries(memories, 0);
    }

    private static double number(String text) {
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? value : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
