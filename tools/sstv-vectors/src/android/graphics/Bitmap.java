// Stand-in for the Android class, so that Robot36 compiles on the JDK (ADR-0063). The audio check never calls it.
package android.graphics;

public class Bitmap {
    public enum Config { ARGB_8888 }

    public static Bitmap createBitmap(int width, int height, Config config) {
        throw new UnsupportedOperationException();
    }

    public static Bitmap createBitmap(int[] colors, int width, int height, Config config) {
        throw new UnsupportedOperationException();
    }

    public int getWidth() {
        throw new UnsupportedOperationException();
    }

    public int getHeight() {
        throw new UnsupportedOperationException();
    }
}
