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

/** What the two radio modules receive. */
public final class ModuleBands {
    public static final float VHF_MIN = 134f;
    public static final float VHF_MAX = 174f;
    public static final float UHF_MIN = 400f;
    public static final float UHF_MAX = 480f;

    private ModuleBands() {
    }

    /** Whether one of the modules receives the frequency. */
    public static boolean isInABand(float frequency) {
        return frequency >= VHF_MIN && frequency <= VHF_MAX
            || frequency >= UHF_MIN && frequency <= UHF_MAX;
    }
}
