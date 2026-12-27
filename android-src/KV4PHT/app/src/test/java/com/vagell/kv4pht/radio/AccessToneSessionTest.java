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
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AccessToneSessionTest {
    private static final long BLOCK_NANOS = 249L * 1_000_000_000L / 16_000;

    private long now;
    private final List<short[]> sent = new ArrayList<>();
    private final List<Long> sentAt = new ArrayList<>();
    private int txActiveFromBlock = 3;
    private int stopAtBlock = Integer.MAX_VALUE;
    private int toneStartedAtBlock = -1;

    private final AccessToneSession.Radio radio = new AccessToneSession.Radio() {
        @Override public boolean isTransmitting() { return sent.size() >= txActiveFromBlock; }
        @Override public boolean isKeyed() { return sent.size() < stopAtBlock; }
        @Override public void send(short[] block) { sent.add(block.clone()); sentAt.add(now); }
        @Override public void toneStarted(short[] tone) { toneStartedAtBlock = sent.size(); }
    };

    private final AccessToneSession.Clock clock = new AccessToneSession.Clock() {
        @Override public long nanoTime() { return now; }
        @Override public void sleepUntil(long deadline) { now = Math.max(now, deadline); }
    };

    private AccessToneSession.Result run(AccessTone tone) throws InterruptedException {
        return new AccessToneSession(radio, clock).run(tone);
    }

    private static boolean isSilent(short[] block) {
        for (short sample : block) if (sample != 0) return false;
        return true;
    }

    @Test public void silenceUntilTransmittingThenWaitThenTone() throws Exception {
        assertEquals(AccessToneSession.Result.FINISHED, run(new AccessTone(1000, 250, 100)));
        // Three blocks until TX_ACTIVE, then 100 ms (1600 samples, 7 blocks) of silence.
        assertEquals(10, toneStartedAtBlock);
        for (int i = 0; i < 10; i++) assertTrue(isSilent(sent.get(i)));
        assertTrue(!isSilent(sent.get(10)));
        // 4000 samples of tone in 17 blocks, then the silence that flushes a partial batch.
        assertEquals(10 + 17 + AccessToneSession.TAIL_BLOCKS, sent.size());
        for (short[] block : sent) assertEquals(249, block.length);
        assertTrue(isSilent(sent.get(sent.size() - 1)));
    }

    @Test public void blocksArePacedByTheClock() throws Exception {
        run(new AccessTone(1000, 250, 0));
        for (int i = 1; i < sentAt.size(); i++) {
            assertEquals(BLOCK_NANOS, sentAt.get(i) - sentAt.get(i - 1), 1);
        }
    }

    @Test public void givesUpAfterTwoSecondsWithoutTransmitting() throws Exception {
        txActiveFromBlock = Integer.MAX_VALUE;
        assertEquals(AccessToneSession.Result.NOT_TRANSMITTING, run(new AccessTone(1000, 250, 0)));
        assertEquals(2_000_000_000L, sent.size() * BLOCK_NANOS, BLOCK_NANOS);
        assertEquals(-1, toneStartedAtBlock);
    }

    @Test public void stopsAtOnceWhenReleased() throws Exception {
        stopAtBlock = 12;
        assertEquals(AccessToneSession.Result.STOPPED, run(new AccessTone(1000, 1000, 0)));
        assertEquals(12, sent.size());
    }

    @Test public void releasingDuringTheTrailingSilenceIsNotCutShort() throws Exception {
        // Three blocks until TX_ACTIVE, 17 of tone, then one of the tail.
        stopAtBlock = 3 + 17 + 1;
        assertEquals(AccessToneSession.Result.FINISHED, run(new AccessTone(1000, 250, 0)));
    }
}
