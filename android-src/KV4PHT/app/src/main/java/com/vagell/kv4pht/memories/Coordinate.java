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

import java.util.Locale;

/** A latitude or a longitude in decimal degrees, as the memory form shows and reads it. */
public final class Coordinate {
    private Coordinate() {
    }

    /** To five decimals, about a metre, without trailing zeros; empty for none. */
    public static String format(@Nullable Double degrees, char separator) {
        if (degrees == null) {
            return "";
        }
        String text = String.format(Locale.US, "%.5f", degrees)
            .replaceAll("0+$", "").replaceAll("\\.$", "");
        return ("-0".equals(text) ? "0" : text).replace('.', separator);
    }

    /** Null for an empty field, NaN for one that is not a number. */
    @Nullable
    public static Double parse(String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(trimmed.replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }
}
