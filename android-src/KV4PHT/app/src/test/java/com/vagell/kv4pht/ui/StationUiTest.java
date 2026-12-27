package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.DialogInterface;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.vagell.kv4pht.R;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StationUiTest {
    private static MainActivity mainActivity() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setTheme(R.style.Theme_KV4PHT);
        activity.setContentView(R.layout.activity_main);
        return activity;
    }

    private static int visibility(MainActivity activity, int id) {
        return activity.findViewById(id).getVisibility();
    }

    @Test public void withACallsignNothingChanges() {
        MainActivity activity = mainActivity();
        StationScreen.apply(activity, "N0CALL", false, true);

        assertEquals(View.VISIBLE, visibility(activity, R.id.pttButton));
        assertEquals(View.GONE, visibility(activity, R.id.noTransmitButton));
        assertEquals(View.VISIBLE, visibility(activity, R.id.aprsCompose));
        assertEquals(View.GONE, visibility(activity, R.id.aprsBlockedNote));
    }

    @Test public void listenOnlyShowsItsNameWherePttWas() {
        MainActivity activity = mainActivity();
        StationScreen.apply(activity, "N0CALL", true, true);

        assertEquals(View.INVISIBLE, visibility(activity, R.id.pttButton));
        assertEquals(View.VISIBLE, visibility(activity, R.id.noTransmitButton));
        assertEquals(activity.getString(R.string.listen_only),
            activity.<TextView>findViewById(R.id.noTransmitButton).getText().toString());
        assertEquals(View.GONE, visibility(activity, R.id.aprsCompose));
        assertEquals(View.VISIBLE, visibility(activity, R.id.aprsBlockedNote));
    }

    @Test public void aMissingCallsignIsNamedToo() {
        MainActivity activity = mainActivity();
        StationScreen.apply(activity, "", false, true);

        assertEquals(activity.getString(R.string.no_callsign),
            activity.<TextView>findViewById(R.id.noTransmitButton).getText().toString());
    }

    @Test public void aprsSwitchedOffTakesItsChatAway() {
        MainActivity activity = mainActivity();
        BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigationView);

        StationScreen.apply(activity, "N0CALL", false, false);
        assertFalse(navigation.getMenu().findItem(R.id.text_chat_mode).isVisible());

        StationScreen.apply(activity, "N0CALL", false, true);
        assertTrue(navigation.getMenu().findItem(R.id.text_chat_mode).isVisible());
    }

    @Test public void theQuestionOnlyClosesWithAChoice() {
        List<String> choices = new ArrayList<>();
        AlertDialog dialog = StationQuestion.show(mainActivity(), "", text -> { },
            (callsign, listenOnly) -> choices.add(callsign + " " + listenOnly));
        ShadowLooper.idleMainLooper();
        assertNotNull(dialog);
        dialog.onBackPressed();
        assertTrue(dialog.isShowing());
        View confirm = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        assertFalse(confirm.isEnabled());

        dialog.<EditText>findViewById(R.id.stationCallsign).setText("  ");
        assertFalse(confirm.isEnabled());
        dialog.<EditText>findViewById(R.id.stationCallsign).setText("n0call");
        assertTrue(confirm.isEnabled());
        confirm.performClick();
        ShadowLooper.idleMainLooper();

        assertEquals(List.of("N0CALL false"), choices);
    }

    @Test public void listenOnlyNeedsNoCallsign() {
        List<String> choices = new ArrayList<>();
        AlertDialog dialog = StationQuestion.show(mainActivity(), "", text -> { },
            (callsign, listenOnly) -> choices.add(callsign + " " + listenOnly));
        ShadowLooper.idleMainLooper();
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertEquals(List.of(" true"), choices);
    }

    @Test public void whatWasTypedComesBack() {
        List<String> typed = new ArrayList<>();
        AlertDialog dialog = StationQuestion.show(mainActivity(), "N0CA", typed::add,
            (callsign, listenOnly) -> { });
        ShadowLooper.idleMainLooper();
        EditText field = dialog.findViewById(R.id.stationCallsign);

        assertEquals("N0CA", field.getText().toString());
        assertTrue(dialog.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled());
        field.setText("N0CALL");
        assertEquals(List.of("N0CALL"), typed.subList(typed.size() - 1, typed.size()));
    }
}
