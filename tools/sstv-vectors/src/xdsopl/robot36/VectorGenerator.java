// The golden vectors of the SSTV decoder (ADR-0063, roadmap 6.1a). Each test signal is encoded as the
// radio's ADPCM and decoded back, as the app receives it, and the unmodified Robot36 decoder processes it
// in blocks of 20 ms. The vector holds the ADPCM and what the decoder made of it: whether each block
// brought new lines, the mode, the image with its first rows pixel by pixel and the mean colour of every
// row, and the mean colour of every row of the scope. In Robot36's package, as its decoder is
// package-private.
//
// Usage: VectorGenerator <input directory> <output file> <source> <name>...
package xdsopl.robot36;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

public final class VectorGenerator {
    private static final int BLOCK_SAMPLES = Signals.SAMPLE_RATE / 50;
    /** Rows of the image kept pixel by pixel; the means of all rows are kept. */
    private static final int PIXEL_ROWS = 16;
    private static final int SCOPE_WIDTH = 640;
    private static final int SCOPE_HEIGHT = 2 * 1280;

    private VectorGenerator() {
    }

    public static void main(String[] args) throws Exception {
        File in = new File(args[0]);
        StringBuilder json = new StringBuilder();
        json.append("{\n  \"generator\": \"tools/sstv-vectors\",\n  \"source\": \"").append(args[2])
                .append("\",\n  \"vectors\": [");
        for (int i = 3; i < args.length; i++) {
            json.append(i == 3 ? "\n" : ",\n").append(vector(args[i], new File(in, args[i] + ".wav")));
        }
        json.append("\n  ]\n}\n");
        try (Writer out = new OutputStreamWriter(new FileOutputStream(args[1]), StandardCharsets.UTF_8)) {
            out.write(json.toString());
        }
    }

    private static String vector(String name, File file) throws Exception {
        short[] signal = Signals.readWav(file);
        byte[] adpcm = Signals.adpcm(signal);
        short[] pcm = Signals.pcm(adpcm, signal.length);
        PixelBuffer scope = new PixelBuffer(SCOPE_WIDTH, SCOPE_HEIGHT);
        PixelBuffer image = new PixelBuffer(800, 616);
        Decoder decoder = new Decoder(scope, image, "Raw", Signals.SAMPLE_RATE);
        StringBuilder newLines = new StringBuilder();
        int scopeRows = 0;
        int lastScopeLine = 0;
        for (int offset = 0; offset < pcm.length; offset += BLOCK_SAMPLES) {
            float[] block = new float[Math.min(BLOCK_SAMPLES, pcm.length - offset)];
            for (int j = 0; j < block.length; j++) {
                block[j] = pcm[offset + j] / 32768f;
            }
            newLines.append(decoder.process(block, 0) ? '1' : '0');
            scopeRows += Math.floorMod(scope.line - lastScopeLine, SCOPE_HEIGHT / 2);
            lastScopeLine = scope.line;
        }
        if (scopeRows >= SCOPE_HEIGHT / 2) {
            throw new IllegalStateException(name + ": the scope wrapped around; shorten the signal");
        }
        int imageRows = Math.max(0, Math.min(image.line, image.height));
        return String.format(Locale.ROOT,
                "    {\n      \"name\": \"%s\",\n      \"input\": {\"samples\": %d, \"adpcm\": \"%s\"},\n"
                        + "      \"expected\": {\n        \"mode\": \"%s\",\n        \"newLines\": \"%s\",\n"
                        + "        \"image\": {\"width\": %d, \"height\": %d, \"line\": %d, \"pixels\": \"%s\", "
                        + "\"rowMeans\": %s},\n"
                        + "        \"scope\": {\"line\": %d, \"rowMeans\": %s}\n      }\n    }",
                name, signal.length, Base64.getEncoder().encodeToString(adpcm), decoder.currentMode.getName(),
                newLines, image.width, image.height, image.line,
                Base64.getEncoder().encodeToString(rgb(image, Math.min(imageRows, PIXEL_ROWS))),
                rowMeans(image, imageRows), scope.line, rowMeans(scope, scope.line));
    }

    private static byte[] rgb(PixelBuffer buffer, int rows) {
        byte[] bytes = new byte[3 * buffer.width * rows];
        for (int i = 0; i < buffer.width * rows; i++) {
            int pixel = buffer.pixels[i];
            bytes[3 * i] = (byte) (pixel >> 16);
            bytes[3 * i + 1] = (byte) (pixel >> 8);
            bytes[3 * i + 2] = (byte) pixel;
        }
        return bytes;
    }

    /** The mean red, green and blue of each of the first `rows` rows, flattened. */
    private static String rowMeans(PixelBuffer buffer, int rows) {
        StringBuilder out = new StringBuilder("[");
        for (int row = 0; row < rows; row++) {
            long[] sum = new long[3];
            for (int x = 0; x < buffer.width; x++) {
                int pixel = buffer.pixels[row * buffer.width + x];
                sum[0] += (pixel >> 16) & 0xff;
                sum[1] += (pixel >> 8) & 0xff;
                sum[2] += pixel & 0xff;
            }
            for (int c = 0; c < 3; c++) {
                out.append(row == 0 && c == 0 ? "" : ", ")
                        .append(String.format(Locale.ROOT, "%.2f", sum[c] / (double) buffer.width));
            }
        }
        return out.append("]").toString();
    }
}
