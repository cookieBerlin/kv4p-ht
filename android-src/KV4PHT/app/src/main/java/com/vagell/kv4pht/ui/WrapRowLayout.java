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
import android.view.ViewGroup;

/**
 * Two groups in one line, the first at the start and the second at the end; the second moves to a
 * line of its own when large text or a narrow screen leave no room for both.
 */
public class WrapRowLayout extends ViewGroup {
    private boolean wrapped;

    public WrapRowLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int available = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        // A group wider than the row wraps its own text.
        int atMost = MeasureSpec.makeMeasureSpec(Math.max(0, available), MeasureSpec.AT_MOST);
        View first = getChildAt(0);
        View second = getChildAt(1);
        first.measure(atMost, unspecified);
        second.measure(atMost, unspecified);
        wrapped = first.getMeasuredWidth() + second.getMeasuredWidth() > available;
        int height = wrapped ? first.getMeasuredHeight() + second.getMeasuredHeight()
            : Math.max(first.getMeasuredHeight(), second.getMeasuredHeight());
        setMeasuredDimension(MeasureSpec.getSize(widthSpec),
            Math.max(getSuggestedMinimumHeight(), height + getPaddingTop() + getPaddingBottom()));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        View first = getChildAt(0);
        View second = getChildAt(1);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int width = right - left;
        // Centres the content in a row that is higher because of its minimum height.
        int content = wrapped ? first.getMeasuredHeight() + second.getMeasuredHeight()
            : Math.max(first.getMeasuredHeight(), second.getMeasuredHeight());
        int start = getPaddingTop()
            + Math.max(0, bottom - top - getPaddingTop() - getPaddingBottom() - content) / 2;
        place(first, rtl ? width - getPaddingRight() - first.getMeasuredWidth() : getPaddingLeft(),
            start);
        place(second, rtl ? getPaddingLeft() : width - getPaddingRight() - second.getMeasuredWidth(),
            wrapped ? start + first.getMeasuredHeight() : start);
    }

    private static void place(View view, int left, int top) {
        view.layout(left, top, left + view.getMeasuredWidth(), top + view.getMeasuredHeight());
    }
}
