package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertNull;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.vagell.kv4pht.R;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

/** Coming back to the app, an open chat counts as seen. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class MainResumeTest {
    @Test public void anOpenChatIsReadOnResume() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions("com.vagell.kv4pht.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = controller.get();
        ShadowLooper.idleMainLooper();
        activity.<BottomNavigationView>findViewById(R.id.bottomNavigationView)
            .setSelectedItemId(R.id.text_chat_mode);
        AprsPage page = ReflectionHelpers.getField(activity, "aprsPage");
        page.openChat("N2CALL");
        controller.pause().stop();
        AprsChatPage chats = page.chats();
        ReflectionHelpers.setField(activity, "callsign", "N0CALL");
        chats.show(Collections.singletonList(AprsEvent.builder().id(1).type(AprsEvent.MESSAGE_TYPE)
            .fromCallsign("N2CALL").toCallsign("N0CALL").body("Hello").firstSeenMs(Long.MAX_VALUE).build()),
            Collections.emptySet());

        controller.restart().start().resume();

        assertNull(activity.<BottomNavigationView>findViewById(R.id.bottomNavigationView)
            .getBadge(R.id.text_chat_mode));
    }
}
