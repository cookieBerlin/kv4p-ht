// Stand-in for the Android class, so that Robot36 compiles on the JDK (ADR-0063). The audio check never calls it.
package android.graphics;

public class Rect {
    public Rect(int left, int top, int right, int bottom) {
        throw new UnsupportedOperationException();
    }
}
