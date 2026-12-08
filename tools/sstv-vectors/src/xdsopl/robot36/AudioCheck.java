// The SSTV audio check (ADR-0063, roadmap 6.0): decodes each test signal with the unmodified Robot36
// decoder, once as it is and once after the radio's IMA ADPCM, at several levels, and measures the
// decoded images against the test card. In Robot36's package, as its decoder is package-private.
//
// Usage: AudioCheck <directory with <mode>.png and <mode>.wav> <output directory> <mode>...
package xdsopl.robot36;

import com.vagell.kv4pht.radio.ImaAdpcm;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

public final class AudioCheck {
    private static final int SAMPLE_RATE = 16000;
    // A 128-byte block of the firmware's RX audio decodes to 249 samples (globals.h).
    private static final int ADPCM_BLOCK_SAMPLES = 249;
    // Peak levels relative to full scale: loud, typical and quiet reception.
    private static final int[] LEVELS_DB = {-1, -12, -24};
    // The colour bars and the grey ramp fill the top three quarters of the card (signals.py). Below them,
    // lines one pixel wide are finer than SSTV can show, with or without ADPCM.
    private static final double BARS_AND_RAMP = 0.75;

    private AudioCheck() {
    }

    public static void main(String[] args) throws Exception {
        File in = new File(args[0]);
        File out = new File(args[1]);
        out.mkdirs();
        try (PrintWriter report = new PrintWriter(new File(out, "report.md"), "UTF-8")) {
            report.println("| Mode | Level | Mode found | Bars and ramp as sent | after ADPCM | Whole card as sent | after ADPCM | Between both |");
            report.println("|---|---|---|---|---|---|---|---|");
            for (int i = 2; i < args.length; i++) {
                String mode = args[i];
                BufferedImage card = ImageIO.read(new File(in, mode + ".png"));
                short[] signal = readWav(new File(in, mode + ".wav"));
                for (int level : LEVELS_DB) {
                    short[] scaled = scale(signal, level);
                    Result clean = decode(scaled);
                    Result adpcm = decode(adpcmRoundTrip(scaled));
                    String name = mode + "_" + -level + "dB";
                    write(clean, new File(out, name + "_clean.png"));
                    write(adpcm, new File(out, name + "_adpcm.png"));
                    report.printf(Locale.ROOT, "| %s | %d dBFS | %s | %s | %s | %s | %s | %s |%n", mode, level,
                            clean.modeName + (clean.modeName.equals(adpcm.modeName) ? "" : " / " + adpcm.modeName),
                            psnr(card, clean.image, BARS_AND_RAMP), psnr(card, adpcm.image, BARS_AND_RAMP),
                            psnr(card, clean.image, 1), psnr(card, adpcm.image, 1), psnr(clean.image, adpcm.image, 1));
                }
            }
        }
    }

    private static final class Result {
        final String modeName;
        final BufferedImage image;

        Result(String modeName, BufferedImage image) {
            this.modeName = modeName;
            this.image = image;
        }
    }

    private static Result decode(short[] pcm) {
        PixelBuffer scope = new PixelBuffer(640, 2 * 1280);
        PixelBuffer image = new PixelBuffer(800, 616);
        Decoder decoder = new Decoder(scope, image, "Raw", SAMPLE_RATE);
        int block = SAMPLE_RATE / 50;
        BufferedImage complete = null;
        for (int offset = 0; offset < pcm.length && complete == null; offset += block) {
            int frames = Math.min(block, pcm.length - offset);
            float[] buffer = new float[frames];
            for (int j = 0; j < frames; j++) {
                buffer[j] = pcm[offset + j] / 32768f;
            }
            decoder.process(buffer, 0);
            complete = completeImage(image);
        }
        if (complete == null) {
            decoder.finish(0);
            complete = completeImage(image);
        }
        String modeName = decoder.currentMode == null ? "none" : decoder.currentMode.getName();
        return new Result(complete == null ? "incomplete" : modeName, complete);
    }

    private static BufferedImage completeImage(PixelBuffer buffer) {
        if (buffer.line != buffer.height) {
            return null;
        }
        BufferedImage image = new BufferedImage(buffer.width, buffer.height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, buffer.width, buffer.height, buffer.pixels, 0, buffer.width);
        return image;
    }

    /** Encodes and decodes the signal in the firmware's blocks, as it travels from the radio to the app. */
    private static short[] adpcmRoundTrip(short[] pcm) {
        ImaAdpcm.Encoder encoder = new ImaAdpcm.Encoder();
        short[] result = new short[pcm.length];
        byte[] block = new byte[ImaAdpcm.encodedSize(ADPCM_BLOCK_SAMPLES)];
        for (int offset = 0; offset < pcm.length; offset += ADPCM_BLOCK_SAMPLES) {
            int samples = Math.min(ADPCM_BLOCK_SAMPLES, pcm.length - offset);
            int bytes = encoder.encodeBlock(pcm, offset, samples, block, 0);
            ImaAdpcm.decodeBlock(block, 0, bytes, result, offset, samples);
        }
        return result;
    }

    private static short[] scale(short[] pcm, int levelDb) {
        int peak = 1;
        for (short sample : pcm) {
            peak = Math.max(peak, Math.abs(sample));
        }
        double factor = 32767 * Math.pow(10, levelDb / 20.0) / peak;
        short[] result = new short[pcm.length];
        for (int i = 0; i < pcm.length; i++) {
            result[i] = (short) Math.round(pcm[i] * factor);
        }
        return result;
    }

    /** Peak signal-to-noise ratio of the RGB values in the top `part` of the image, in dB; higher is closer. */
    private static String psnr(BufferedImage expected, BufferedImage actual, double part) {
        if (expected == null || actual == null) {
            return "–";
        }
        if (expected.getWidth() != actual.getWidth() || expected.getHeight() != actual.getHeight()) {
            return "size " + actual.getWidth() + "×" + actual.getHeight();
        }
        int rows = (int) (expected.getHeight() * part);
        double sum = 0;
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < expected.getWidth(); x++) {
                int a = expected.getRGB(x, y);
                int b = actual.getRGB(x, y);
                for (int shift = 0; shift <= 16; shift += 8) {
                    double d = ((a >> shift) & 0xff) - ((b >> shift) & 0xff);
                    sum += d * d;
                }
            }
        }
        double mse = sum / (3.0 * expected.getWidth() * rows);
        return mse == 0 ? "∞" : String.format(Locale.ROOT, "%.1f dB", 10 * Math.log10(255 * 255 / mse));
    }

    private static void write(Result result, File file) throws IOException {
        if (result.image != null) {
            ImageIO.write(result.image, "png", file);
        }
    }

    private static short[] readWav(File file) throws IOException, UnsupportedAudioFileException {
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
