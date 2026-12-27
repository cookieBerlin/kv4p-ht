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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns the CSV export of the DARC repeater lists (relaislisten.darc.de) into memories. */
public final class DarcImport {
    private static final String HEADER = "Call;QRG;Input";
    private static final Pattern LEADING_NUMBER = Pattern.compile("^-?\\d+(\\.\\d+)?");
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    // The columns by their place; the export misspells a name now and then.
    private static final int CALL = 0;
    private static final int QRG = 1;
    private static final int INPUT = 2;
    private static final int INFO = 4;
    private static final int LATITUDE = 5;
    private static final int LONGITUDE = 6;
    private static final int CTCSS = 7;
    private static final int MODE = 8;

    private DarcImport() {
    }

    /** What importing the file into {@code group} would do; null if it is not a DARC list. */
    @Nullable
    public static RepeaterImport.Preview preview(String text, String group, List<ChannelMemory> existing,
                                                 @Nullable RepeaterImport.Tone tone) {
        RepeaterImport.Entries entries = entries(text, group);
        return entries == null ? null : RepeaterImport.preview(entries, group, existing, tone);
    }

    /** The FM repeaters and the beacons as memories of {@code group}; null if not a DARC list. */
    @Nullable
    public static RepeaterImport.Entries entries(String text, String group) {
        List<String> records = RepeaterImport.records(text);
        List<ChannelMemory> memories = new ArrayList<>();
        int otherModes = 0;
        if (records.isEmpty()) {
            return new RepeaterImport.Entries(memories, 0);
        }
        if (!records.get(0).startsWith(HEADER)) {
            return null;
        }
        for (String record : records.subList(1, records.size())) {
            List<String> values = RepeaterImport.columns(record, ';');
            Double frequency = number(column(values, QRG));
            if (values.size() < 3 || frequency == null) {
                continue;
            }
            if (!isFm(column(values, MODE))) {
                otherModes++;
                continue;
            }
            memories.add(memory(values, group, frequency));
        }
        return new RepeaterImport.Entries(memories, otherModes);
    }

    private static ChannelMemory memory(List<String> values, String group, double frequency) {
        ChannelMemory memory = RepeaterImport.entry(column(values, CALL), group, (float) frequency);
        Double ctcss = number(column(values, CTCSS));
        memory.txTone = ToneHelper.normalizeTone(ctcss == null ? "" : Double.toString(ctcss));
        memory.comment = column(values, INFO);
        memory.latitude = degrees(column(values, LATITUDE));
        memory.longitude = degrees(column(values, LONGITUDE));
        String input = column(values, INPUT);
        if ("Beacon".equalsIgnoreCase(input)) {
            memory.kind = ChannelMemory.KIND_BEACON;
            return memory;
        }
        Double inputFrequency = number(input);
        if (inputFrequency != null) {
            int khz = (int) Math.round((inputFrequency - frequency) * 1000);
            memory.offset = khz < 0 ? ChannelMemory.OFFSET_DOWN
                : khz > 0 ? ChannelMemory.OFFSET_UP : ChannelMemory.OFFSET_NONE;
            memory.offsetKhz = Math.abs(khz);
        }
        return memory;
    }

    private static String column(List<String> values, int index) {
        return index < values.size() ? values.get(index) : "";
    }

    /** An entry without a mode is FM, as is one that names FM among others, such as "FM/DMR". */
    private static boolean isFm(String mode) {
        return mode.isEmpty()
            || Arrays.asList(mode.toUpperCase(Locale.US).split("[^\\p{L}\\p{N}]+")).contains("FM");
    }

    /** A number with a decimal comma or point, and maybe a unit after it, as in "88,5Hz". */
    @Nullable
    private static Double number(String text) {
        Matcher matcher = LEADING_NUMBER.matcher(text.replace(',', '.'));
        return matcher.find() ? Double.valueOf(matcher.group()) : null;
    }

    /** Degrees, minutes, maybe seconds and the hemisphere, or a decimal; south and west negative. */
    @Nullable
    static Double degrees(String text) {
        if (text.isEmpty()) {
            return null;
        }
        char hemisphere = text.charAt(text.length() - 1);
        if ("NSEOW".indexOf(hemisphere) < 0) {
            return number(text);
        }
        Matcher matcher = DIGITS.matcher(text);
        double value = 0;
        double divisor = 1;
        int parts = 0;
        while (matcher.find()) {
            if (++parts > 3) {
                return null;
            }
            value += Double.parseDouble(matcher.group()) / divisor;
            divisor *= 60;
        }
        if (parts == 0) {
            return null;
        }
        return hemisphere == 'S' || hemisphere == 'W' ? -value : value;
    }
}
