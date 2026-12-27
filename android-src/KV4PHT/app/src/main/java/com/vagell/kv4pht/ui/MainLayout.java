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

import android.app.Activity;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.widget.LinearLayoutCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.vagell.kv4pht.R;

/**
 * Adapts the one layout of the main screen to its size. The activity is not recreated when the
 * phone turns, so this changes the views rather than relying on resource qualifiers.
 */
final class MainLayout {
    /** Below this height, the frequency and the lists stand side by side. */
    private static final int COMPACT_HEIGHT_DP = 500;
    /** Below this height, the frequency is smaller so that the list keeps some room. */
    private static final int SHORT_HEIGHT_DP = 650;
    private static final int WIDE_WIDTH_DP = 600;

    private MainLayout() {
    }

    static void apply(Activity activity) {
        apply(activity, activity.getResources().getConfiguration());
    }

    static void apply(Activity activity, Configuration configuration) {
        boolean compact = configuration.screenHeightDp < COMPACT_HEIGHT_DP;
        boolean smallText = configuration.screenHeightDp < SHORT_HEIGHT_DP;
        Resources resources = activity.getResources();

        LinearLayoutCompat pane = activity.findViewById(R.id.mainPane);
        pane.setOrientation(compact ? LinearLayoutCompat.HORIZONTAL : LinearLayoutCompat.VERTICAL);
        // Stays as high as its content: a part of it would otherwise stretch to the full height.
        half(activity.findViewById(R.id.frequencyContainer), compact,
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        half(activity.findViewById(R.id.listPane), compact,
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);

        topMargin(activity, R.id.topBar, pixels(resources, compact,
            R.dimen.main_top_margin, R.dimen.main_top_margin_compact));
        textSize(activity, R.id.activeMemoryName, resources.getDimension(smallText
            ? R.dimen.main_memory_name_text_compact : R.dimen.main_memory_name_text));
        textSize(activity, R.id.activeFrequency, resources.getDimension(smallText
            ? R.dimen.main_frequency_text_compact : R.dimen.main_frequency_text));

        BottomNavigationView navigation = activity.findViewById(R.id.bottomNavigationView);
        // The Voice tab has no visible icon, so a low bar shows the labels of both tabs only.
        navigation.setItemIconSize(pixels(resources, compact,
            R.dimen.main_nav_icon_size, R.dimen.main_nav_icon_size_compact));
        navigation.setItemActiveIndicatorEnabled(!compact);
        navigation.setItemPaddingTop(pixels(resources, compact,
            R.dimen.main_nav_item_padding_top, R.dimen.main_nav_item_padding_top_compact));
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) navigation.getLayoutParams();
        params.height = pixels(resources, compact,
            R.dimen.main_nav_height, R.dimen.main_nav_height_compact);
        params.topMargin = pixels(resources, compact,
            R.dimen.main_nav_margin, R.dimen.main_nav_margin_compact);
        navigation.setLayoutParams(params);

        View ptt = activity.findViewById(R.id.pttButton);
        params = (ViewGroup.MarginLayoutParams) ptt.getLayoutParams();
        params.width = pixels(resources, compact,
            R.dimen.main_ptt_size, R.dimen.main_ptt_size_compact);
        params.height = params.width;
        params.topMargin = pixels(resources, compact,
            R.dimen.main_ptt_margin, R.dimen.main_ptt_margin_compact);
        ptt.setLayoutParams(params);

        // Keeps Scan clear of the PTT button when the list pane starts at the middle.
        View scanRow = (View) activity.findViewById(R.id.scanButton).getParent();
        params = (ViewGroup.MarginLayoutParams) scanRow.getLayoutParams();
        params.leftMargin = pixels(resources, compact,
            R.dimen.main_scan_row_margin, R.dimen.main_scan_row_margin_compact);
        scanRow.setLayoutParams(params);

        View controls = activity.findViewById(R.id.radioControls);
        params = (ViewGroup.MarginLayoutParams) controls.getLayoutParams();
        params.topMargin = pixels(resources, compact,
            R.dimen.main_controls_margin, R.dimen.main_controls_margin_compact);
        // On a tablet, up and down would otherwise sit far from VFO A and B.
        params.width = !compact && configuration.screenWidthDp >= WIDE_WIDTH_DP
            ? resources.getDimensionPixelSize(R.dimen.main_controls_max_width)
            : ViewGroup.LayoutParams.MATCH_PARENT;
        controls.setLayoutParams(params);
    }

    /** Gives a pane half of the width when compact, and its usual height otherwise. */
    private static void half(View view, boolean compact, int compactHeight, int height, float weight) {
        LinearLayoutCompat.LayoutParams params = (LinearLayoutCompat.LayoutParams) view.getLayoutParams();
        params.width = compact ? 0 : ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = compact ? compactHeight : height;
        params.weight = compact ? 1 : weight;
        view.setLayoutParams(params);
    }

    private static int pixels(Resources resources, boolean compact, int normal, int compactValue) {
        // Offsets, unlike sizes, may be negative.
        return resources.getDimensionPixelOffset(compact ? compactValue : normal);
    }

    private static void topMargin(Activity activity, int id, int margin) {
        View view = activity.findViewById(id);
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        params.topMargin = margin;
        view.setLayoutParams(params);
    }

    private static void textSize(Activity activity, int id, float pixels) {
        ((TextView) activity.findViewById(id)).setTextSize(TypedValue.COMPLEX_UNIT_PX, pixels);
    }
}
