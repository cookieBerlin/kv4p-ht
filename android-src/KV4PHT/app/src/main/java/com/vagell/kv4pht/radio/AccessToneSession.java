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

import java.util.Arrays;

/**
 * One access tone on air: silence until the radio transmits, the wait in silence, then the tone.
 * The blocks are paced by the clock, like the microphone.
 */
public final class AccessToneSession {
    public enum Result { FINISHED, STOPPED, NOT_TRANSMITTING }

    /** The keyed radio. */
    public interface Radio {
        /** The radio reports TX_ACTIVE. */
        boolean isTransmitting();

        /** False once the button is released or the transmission has ended otherwise. */
        boolean isKeyed();

        void send(short[] block);

        void toneStarted(short[] tone);

        /** All of the tone has been sent; only silence follows. */
        default void toneFinished() {
        }
    }

    public interface Clock {
        long nanoTime();

        void sleepUntil(long nanoTime) throws InterruptedException;
    }

    private static final long ON_AIR_TIMEOUT_NANOS = 2_000_000_000L;
    private static final long BLOCK_NANOS =
        RadioAudioService.AUDIO_FRAME_SAMPLES * 1_000_000_000L / RadioAudioService.AUDIO_SAMPLE_RATE;
    /** Silence after the tone, so that no partly filled BLE batch holds back its end. */
    static final int TAIL_BLOCKS = 3;

    private final Radio radio;
    private final Clock clock;
    private long deadline;

    public AccessToneSession(Radio radio, Clock clock) {
        this.radio = radio;
        this.clock = clock;
    }

    public Result run(AccessTone tone) throws InterruptedException {
        short[] silence = new short[RadioAudioService.AUDIO_FRAME_SAMPLES];
        deadline = clock.nanoTime();
        long waited = 0;
        while (!radio.isTransmitting()) {
            if (waited >= ON_AIR_TIMEOUT_NANOS) return Result.NOT_TRANSMITTING;
            if (!sendPaced(silence)) return Result.STOPPED;
            waited += BLOCK_NANOS;
        }
        for (int i = 0; i < tone.waitSamples(); i += silence.length) {
            if (!sendPaced(silence)) return Result.STOPPED;
        }
        short[] samples = tone.samples();
        radio.toneStarted(samples);
        for (int start = 0; start < samples.length; start += silence.length) {
            // copyOfRange pads the last block with silence.
            if (!sendPaced(Arrays.copyOfRange(samples, start, start + silence.length))) {
                return Result.STOPPED;
            }
        }
        radio.toneFinished();
        // Releasing now cuts nothing short.
        for (int i = 0; i < TAIL_BLOCKS && sendPaced(silence); i++) {
            // sendPaced does the work.
        }
        return Result.FINISHED;
    }

    /** Sends one block and waits until the next is due; false if the transmission has ended. */
    private boolean sendPaced(short[] block) throws InterruptedException {
        if (!radio.isKeyed()) return false;
        // The sender may change the buffer it is given.
        radio.send(block.clone());
        deadline += BLOCK_NANOS;
        clock.sleepUntil(deadline);
        return true;
    }
}
