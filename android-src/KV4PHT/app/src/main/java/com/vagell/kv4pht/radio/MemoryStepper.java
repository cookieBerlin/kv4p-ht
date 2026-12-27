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

package com.vagell.kv4pht.radio;

import androidx.annotation.Nullable;

import com.vagell.kv4pht.data.ChannelMemory;

import java.util.ArrayList;
import java.util.List;

/** Previous and next memory of the shown list, skipping what the module cannot receive. */
public final class MemoryStepper {
    private MemoryStepper() {
    }

    @Nullable
    public static ChannelMemory neighbour(List<ChannelMemory> shown, int currentId, int direction,
                                          float min, float max) {
        List<ChannelMemory> receivable = new ArrayList<>();
        int current = -1;
        for (ChannelMemory memory : shown) {
            if (!isReceivable(memory, min, max)) continue;
            if (memory.memoryId == currentId) current = receivable.size();
            receivable.add(memory);
        }
        if (receivable.isEmpty()) return null;
        if (current < 0) {
            return receivable.get(direction > 0 ? 0 : receivable.size() - 1);
        }
        return receivable.get(Math.floorMod(current + direction, receivable.size()));
    }

    private static boolean isReceivable(ChannelMemory memory, float min, float max) {
        try {
            float frequency = Float.parseFloat(memory.frequency);
            return frequency >= min && frequency <= max;
        } catch (NumberFormatException | NullPointerException e) {
            return false;
        }
    }
}
