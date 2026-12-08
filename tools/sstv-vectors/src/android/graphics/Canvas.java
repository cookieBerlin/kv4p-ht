// Stand-in for the Android class, so that Robot36 compiles on the JDK (ADR-0063). The audio check never calls it.
package android.graphics;

public class Canvas {
    public Canvas(Bitmap bitmap) {
        throw new UnsupportedOperationException();
    }

    public void drawBitmap(Bitmap bitmap, Rect source, Rect destination, Paint paint) {
        throw new UnsupportedOperationException();
    }
}
