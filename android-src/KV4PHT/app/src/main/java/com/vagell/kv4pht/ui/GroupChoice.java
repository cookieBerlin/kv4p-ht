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

import android.content.Context;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;

import androidx.annotation.StringRes;

import com.vagell.kv4pht.R;

import java.util.ArrayList;
import java.util.List;

/** Chooses a group, none or a new one: a choice instead of free text, so a typo adds no group. */
final class GroupChoice {
    /** Ends the entries that are no group, so that a group with the same words stays a group. */
    private static final String NO_GROUP_MARK = "\u2063"; // Invisible separator.
    private final AutoCompleteTextView choice;
    private final View newGroupLayout;
    private final EditText newGroup;
    private final boolean allowsNone;

    GroupChoice(AutoCompleteTextView choice, View newGroupLayout, EditText newGroup, boolean allowsNone) {
        this.choice = choice;
        this.newGroupLayout = newGroupLayout;
        this.newGroup = newGroup;
        this.allowsNone = allowsNone;
        choice.setOnItemClickListener((parent, view, position, id) -> showNewGroup());
    }

    /** Offers the groups and chooses {@code group}; one that does not exist yet opens as new. */
    void show(List<String> groups, String group) {
        Context context = choice.getContext();
        List<String> items = new ArrayList<>();
        if (allowsNone) {
            items.add(entry(R.string.no_group));
        }
        items.addAll(groups);
        items.add(entry(R.string.new_group_choice));
        DropdownAdapter.set(choice, items);
        if (groups.contains(group)) {
            choice.setText(group, false);
        } else if (group.isEmpty() && allowsNone) {
            choice.setText(entry(R.string.no_group), false);
        } else {
            choice.setText(entry(R.string.new_group_choice), false);
            newGroup.setText(group);
        }
        showNewGroup();
    }

    private String entry(@StringRes int label) {
        return choice.getContext().getString(label) + NO_GROUP_MARK;
    }

    void showNewGroup() {
        newGroupLayout.setVisibility(isNew() ? View.VISIBLE : View.GONE);
    }

    private boolean isNew() {
        return choice.getText().toString().equals(entry(R.string.new_group_choice));
    }

    /** The chosen group; empty for none. */
    String group() {
        if (isNew()) {
            return newGroup.getText().toString().trim();
        }
        String chosen = choice.getText().toString();
        return chosen.equals(entry(R.string.no_group)) ? "" : chosen;
    }
}
