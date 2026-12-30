// What the audio check and the vector generator share (ADR-0063): reading the test signals, and the
// radio's IMA ADPCM, as the unmodified Android code encodes and decodes it in the firmware's blocks.
package xdsopl.robot36;

import com.vagell.kv4pht.radio.ImaAdpcm;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

final class Signals {
    static final int SAMPLE_RATE = 16000;
    // A 128-byte block of the firmware's RX audio decodes to 249 samples (globals.h).
    static final int ADPCM_BLOCK_SAMPLES = 249;

    private Signals() {
    }

    /** Encodes the signal in the firmware's blocks, as the radio sends it to the app. */
    static byte[] adpcm(short[] pcm) {
        ImaAdpcm.Encoder encoder = new ImaAdpcm.Encoder();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] block = new byte[ImaAdpcm.encodedSize(ADPCM_BLOCK_SAMPLES)];
        for (int offset = 0; offset < pcm.length; offset += ADPCM_BLOCK_SAMPLES) {
            int samples = Math.min(ADPCM_BLOCK_SAMPLES, pcm.length - offset);
            out.write(block, 0, encoder.encodeBlock(pcm, offset, samples, block, 0));
        }
        return out.toByteArray();
    }

    /** Decodes the blocks of `adpcm` back into `samples` samples, as the app receives them. */
    static short[] pcm(byte[] adpcm, int samples) {
        short[] result = new short[samples];
        int blockBytes = ImaAdpcm.encodedSize(ADPCM_BLOCK_SAMPLES);
        for (int block = 0; block * ADPCM_BLOCK_SAMPLES < samples; block++) {
            int offset = block * ADPCM_BLOCK_SAMPLES;
            int count = Math.min(ADPCM_BLOCK_SAMPLES, samples - offset);
            int bytes = Math.min(blockBytes, adpcm.length - block * blockBytes);
            ImaAdpcm.decodeBlock(adpcm, block * blockBytes, bytes, result, offset, count);
        }
        return result;
    }

    static short[] readWav(File file) throws IOException, UnsupportedAudioFileException {
        try (AudioInputStream stream = AudioSystem.getAudioInputStream(file)) {
            if (stream.getFormat().getSampleRate() != SAMPLE_RATE || stream.getFormat().getChannels() != 1
                    || stream.getFormat().getSampleSizeInBits() != 16) {
                throw new IOException(file + ": expected 16 kHz, mono, 16 bit");
            }
            byte[] bytes = stream.readAllBytes();
            short[] pcm = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            return pcm;
        }
    }
}
