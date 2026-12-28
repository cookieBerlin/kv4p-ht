package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import com.vagell.kv4pht.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NoTransmitLayoutTest {
    @Test public void withLargeTextListenOnlyStaysAboveTheNavigation() {
        RuntimeEnvironment.setFontScale(2f);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setTheme(R.style.Theme_KV4PHT);
        activity.setContentView(R.layout.activity_main);
        StationScreen.apply(activity, "N0CALL", true, true);
        ViewGroup content = activity.findViewById(android.R.id.content);
        content.measure(View.MeasureSpec.makeMeasureSpec(822, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1700, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 822, 1700);

        Rect button = bounds(content, activity.findViewById(R.id.noTransmitButton));
        Rect navigation = bounds(content, activity.findViewById(R.id.bottomNavigationView));

        assertTrue(button + " over " + navigation, button.bottom <= navigation.top);
    }

    private static Rect bounds(ViewGroup root, View view) {
        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        root.offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }
}
