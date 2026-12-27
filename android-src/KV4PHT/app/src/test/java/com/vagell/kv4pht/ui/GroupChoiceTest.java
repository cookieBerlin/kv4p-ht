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

package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;

import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import com.vagell.kv4pht.R;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class GroupChoiceTest {
    private final MainActivity context = Robolectric.buildActivity(MainActivity.class).get();

    private String chosen(String group) {
        GroupChoice choice = new GroupChoice(new AutoCompleteTextView(context), new View(context),
            new EditText(context), true);
        choice.show(Collections.singletonList(group), group);
        return choice.group();
    }

    @Test public void aGroupNamedLikeTheEntryForNoneStaysAGroup() {
        String name = context.getString(R.string.no_group);
        assertEquals(name, chosen(name));
    }

    @Test public void aGroupNamedLikeTheEntryForANewOneStaysAGroup() {
        String name = context.getString(R.string.new_group_choice);
        assertEquals(name, chosen(name));
    }
}
