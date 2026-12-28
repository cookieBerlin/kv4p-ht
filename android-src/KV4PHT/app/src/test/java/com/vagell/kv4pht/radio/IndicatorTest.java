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

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class IndicatorTest {
    @Test public void radioIndicatorFollowsTheRadio() {
        assertEquals(RadioIndicator.NO_RADIO, RadioIndicator.of(false, true, false));
        assertEquals(RadioIndicator.TX, RadioIndicator.of(true, true, false));
        assertEquals(RadioIndicator.RX, RadioIndicator.of(true, false, false));
        assertEquals(RadioIndicator.IDLE, RadioIndicator.of(true, false, true));
    }

    @Test public void aprsIndicatorIsOnWithBeaconOrDigipeater() {
        AprsIndicator indicator = new AprsIndicator();
        assertEquals(AprsIndicator.State.OFF, indicator.state(0));
        indicator.setActive(true, false);
        assertEquals(AprsIndicator.State.ON, indicator.state(0));
        indicator.setActive(false, true);
        assertEquals(AprsIndicator.State.ON, indicator.state(0));
        indicator.setActive(false, false);
        assertEquals(AprsIndicator.State.OFF, indicator.state(0));
    }

    @Test public void aprsIndicatorFlashesBrieflyForAPacket() {
        AprsIndicator indicator = new AprsIndicator();
        indicator.setActive(true, false);
        indicator.packet(1_000);
        assertEquals(AprsIndicator.State.FLASH, indicator.state(1_000 + AprsIndicator.FLASH_MS - 1));
        assertEquals(AprsIndicator.State.ON, indicator.state(1_000 + AprsIndicator.FLASH_MS));
    }

    @Test public void aprsIndicatorStaysOffForPacketsWhileInactive() {
        AprsIndicator indicator = new AprsIndicator();
        indicator.packet(1_000);
        assertEquals(AprsIndicator.State.OFF, indicator.state(1_001));
    }
}
