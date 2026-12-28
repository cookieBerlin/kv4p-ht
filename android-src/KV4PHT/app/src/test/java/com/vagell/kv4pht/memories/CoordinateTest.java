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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CoordinateTest {
    @Test public void formatsToFiveDecimalsWithoutTrailingZeros() {
        assertEquals("52.51667", Coordinate.format(52.516666666, '.'));
        assertEquals("-12,5", Coordinate.format(-12.5, ','));
        assertEquals("13", Coordinate.format(13.0, '.'));
        assertEquals("0", Coordinate.format(-0.0000001, '.'));
        assertEquals("", Coordinate.format(null, '.'));
    }

    @Test public void parsesCommaOrPointNothingOrNaN() {
        assertEquals(52.5, Coordinate.parse(" 52,5 "), 0);
        assertEquals(-1.25, Coordinate.parse("-1.25"), 0);
        assertNull(Coordinate.parse("  "));
        assertTrue(Coordinate.parse("north").isNaN());
    }
}
