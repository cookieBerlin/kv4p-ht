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

package com.vagell.kv4pht.ui;

import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.ChannelMemory;

/** The symbol and name of each kind of memory, the same everywhere. */
final class MemoryKinds {
    static final String[] ALL = {ChannelMemory.KIND_FREQUENCY, ChannelMemory.KIND_REPEATER,
        ChannelMemory.KIND_BEACON};

    private MemoryKinds() {
    }

    static int name(String kind) {
        if (ChannelMemory.KIND_REPEATER.equals(kind)) {
            return R.string.kind_repeater;
        }
        return ChannelMemory.KIND_BEACON.equals(kind) ? R.string.kind_beacon : R.string.kind_frequency;
    }

    static int icon(String kind) {
        if (ChannelMemory.KIND_REPEATER.equals(kind)) {
            return R.drawable.ic_kind_repeater;
        }
        return ChannelMemory.KIND_BEACON.equals(kind)
            ? R.drawable.ic_kind_beacon : R.drawable.ic_kind_frequency;
    }
}
