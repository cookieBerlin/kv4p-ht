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
import com.vagell.kv4pht.radio.AccessTone;

/** The tone of the active memory, which may have its own, or else that of the settings. */
public final class AccessToneChoice {
    private AccessToneChoice() {
    }

    /** Takes the stored settings and the active memory, if any; null while the tone is off. */
    @Nullable
    public static AccessTone of(@Nullable String frequency, @Nullable String lengthMs,
                                @Nullable String waitMs, @Nullable ChannelMemory memory) {
        if (memory != null && memory.accessToneHz != null) {
            frequency = Integer.toString(memory.accessToneHz);
        }
        if (memory != null && memory.accessToneLengthMs != null) {
            lengthMs = Integer.toString(memory.accessToneLengthMs);
        }
        return AccessTone.fromSettings(frequency, lengthMs, waitMs);
    }
}
