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

import java.util.Locale;

/** Steps the VFO from channel to channel, as the Apple app does. */
public final class FrequencyStepper {
    private static final long WIDE_HZ = 25_000;
    private static final long NARROW_HZ = 12_500;
    /** A float in MHz is only close to a frequency; 50 Hz keeps half of 12.5 kHz. */
    private static final long RESOLUTION_HZ = 50;

    private FrequencyStepper() {
    }

    /**
     * @param direction 1 for up, -1 for down
     * @return the next channel within the module limits, or {@code frequency} if it is no number
     */
    public static String step(String frequency, int direction, boolean wide, float min, float max) {
        final double megahertz;
        try {
            megahertz = Double.parseDouble(frequency);
        } catch (NumberFormatException e) {
            return frequency;
        }
        long raster = wide ? WIDE_HZ : NARROW_HZ;
        long hertz = Math.round(megahertz * 1_000_000 / RESOLUTION_HZ) * RESOLUTION_HZ;
        long below = hertz - Math.floorMod(hertz, raster);
        // Off the raster, the first step goes to the next channel in that direction.
        long start = direction < 0 && below != hertz ? below + raster : below;
        long stepped = start + direction * raster;
        long lowest = Math.round((double) min * 1_000_000);
        long highest = Math.round((double) max * 1_000_000);
        long clamped = Math.max(lowest, Math.min(stepped, highest));
        return String.format(Locale.US, "%.4f", clamped / 1_000_000d);
    }
}
