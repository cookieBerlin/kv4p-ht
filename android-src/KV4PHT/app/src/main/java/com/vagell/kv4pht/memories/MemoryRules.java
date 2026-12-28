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

import java.util.Locale;

/** What the memory form and the lists know about a memory. */
public final class MemoryRules {
    /** Imported cross-band repeaters split far more than repeaters within a band. */
    private static final int HIGHEST_OFFSET_KHZ = 500_000;

    private MemoryRules() {
    }

    /** What keeps a memory from being saved. */
    public enum Problem { NAME, FREQUENCY, OFFSET, POSITION_PAIR, LATITUDE, LONGITUDE }

    /**
     * An entered frequency of either band as stored, such as "146.7000" for "1467"; null if no
     * module receives it.
     */
    @Nullable
    public static String frequency(String entered) {
        float value;
        try {
            value = Float.parseFloat(entered.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
        if (!Float.isFinite(value)) {
            return null;
        }
        while (value > 500) {
            value /= 10;
        }
        return ModuleBands.isInABand(value) ? format(value) : null;
    }

    public static String format(float frequency) {
        return String.format(Locale.US, "%.4f", frequency);
    }

    /** The first problem of the entered values; null if the memory can be saved. */
    @Nullable
    public static Problem problem(String name, String frequency, int offset, String offsetKhz,
                                  @Nullable Double latitude, @Nullable Double longitude) {
        if (name.trim().isEmpty()) {
            return Problem.NAME;
        }
        if (frequency(frequency) == null) {
            return Problem.FREQUENCY;
        }
        if (offset != ChannelMemory.OFFSET_NONE && offsetKhz(offsetKhz) < 0) {
            return Problem.OFFSET;
        }
        return positionProblem(latitude, longitude);
    }

    /** The offset in kHz; -1 if the text is not one. */
    public static int offsetKhz(String text) {
        try {
            int value = Integer.parseInt(text.trim());
            return value >= 0 && value <= HIGHEST_OFFSET_KHZ ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @Nullable
    private static Problem positionProblem(@Nullable Double latitude, @Nullable Double longitude) {
        if (latitude == null && longitude == null) {
            return null;
        }
        if (latitude == null || longitude == null) {
            return Problem.POSITION_PAIR;
        }
        if (!(Math.abs(latitude) <= 90)) {
            return Problem.LATITUDE;
        }
        return Math.abs(longitude) <= 180 ? null : Problem.LONGITUDE;
    }

    /** Where the memory transmits; the RX frequency itself without an offset. */
    public static float transmitFrequency(ChannelMemory memory) {
        float frequency = Float.parseFloat(memory.frequency);
        if (memory.offset == ChannelMemory.OFFSET_UP) {
            return frequency + memory.offsetKhz / 1000f;
        }
        if (memory.offset == ChannelMemory.OFFSET_DOWN) {
            return frequency - memory.offsetKhz / 1000f;
        }
        return frequency;
    }

    /** Whether a module with this range receives the memory; unreadable ones stay visible. */
    public static boolean isReceivable(ChannelMemory memory, float min, float max) {
        try {
            float frequency = Float.parseFloat(memory.frequency);
            return frequency >= min && frequency <= max;
        } catch (NumberFormatException | NullPointerException e) {
            return true;
        }
    }
}
