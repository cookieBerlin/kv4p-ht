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

/** What the APRS light shows: off, on while beaconing or digipeating, flashing for a packet. */
public final class AprsIndicator {
    public static final long FLASH_MS = 400;

    public enum State { OFF, ON, FLASH }

    private boolean active;
    private long flashUntil;

    public void setActive(boolean beaconing, boolean digipeating) {
        active = beaconing || digipeating;
    }

    /** A packet was received or sent. */
    public void packet(long nowMs) {
        flashUntil = nowMs + FLASH_MS;
    }

    public State state(long nowMs) {
        if (!active) return State.OFF;
        return nowMs < flashUntil ? State.FLASH : State.ON;
    }
}
