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

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ScrollView;

import androidx.annotation.Nullable;

/**
 * Takes the height of its content, but leaves some to the view below it: with large text the
 * frequency block scrolls rather than push the memory list or the buttons below it off the screen.
 */
public class ReservingScrollView extends ScrollView {
    private View below;
    private int minimumLeft;

    public ReservingScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /**
     * Leaves room for {@code below}, as high as it is at this text size, and {@code minimum}
     * pixels besides. A null {@code below} reserves nothing.
     */
    void reserve(@Nullable View below, int minimum) {
        this.below = below;
        minimumLeft = minimum;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (below != null && MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
            int reserved = minimumLeft;
            if (below.getVisibility() != GONE) {
                below.measure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                reserved += below.getMeasuredHeight();
            }
            heightSpec = MeasureSpec.makeMeasureSpec(
                Math.max(0, MeasureSpec.getSize(heightSpec) - reserved), MeasureSpec.AT_MOST);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
