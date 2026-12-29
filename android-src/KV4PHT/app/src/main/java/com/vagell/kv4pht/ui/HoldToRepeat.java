/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.ui;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;

/** A button that acts once per tap, and again and again while held. */
final class HoldToRepeat {
    static final long FIRST_REPEAT_MS = 500;
    static final long REPEAT_MS = 150;

    private HoldToRepeat() {
    }

    @SuppressLint("ClickableViewAccessibility") // The click listener stays the accessible action.
    static void attach(View button, Runnable action) {
        boolean[] repeated = {false};
        Runnable repeat = new Runnable() {
            @Override public void run() {
                if (!button.isEnabled() || !button.isPressed()) return;
                repeated[0] = true;
                action.run();
                button.postDelayed(this, REPEAT_MS);
            }
        };
        button.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                repeated[0] = false;
                view.postDelayed(repeat, FIRST_REPEAT_MS);
            } else if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                view.removeCallbacks(repeat);
            }
            return false;
        });
        button.setOnClickListener(view -> {
            if (!repeated[0]) action.run();
            repeated[0] = false;
        });
    }
}
