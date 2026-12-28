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

import android.content.res.Resources;

import com.vagell.kv4pht.R;
import com.vagell.kv4pht.memories.RepeaterImport;

import java.util.ArrayList;
import java.util.List;

/** What an import preview says. */
final class ImportText {
    private ImportText() {
    }

    /** "2 repeaters", "1 repeater and 3 beacons", "2 beacons". */
    static String imported(Resources resources, RepeaterImport.Preview preview) {
        int beacons = preview.beacons();
        int repeaters = preview.repeaters();
        String counted = resources.getQuantityString(R.plurals.count_repeaters, repeaters, repeaters);
        if (beacons == 0) {
            return counted;
        }
        String countedBeacons = resources.getQuantityString(R.plurals.count_beacons, beacons, beacons);
        return repeaters == 0 ? countedBeacons
            : resources.getString(R.string.import_and, counted, countedBeacons);
    }

    static String summary(Resources resources, RepeaterImport.Preview preview) {
        String imported = imported(resources, preview);
        String summary = preview.completed.isEmpty()
            ? resources.getString(R.string.import_to_import, imported)
            : resources.getString(R.string.import_to_import_and_complete, imported, preview.completed.size());
        List<String> leftOut = new ArrayList<>();
        if (preview.otherModes > 0) {
            leftOut.add(resources.getString(R.string.import_other_modes, preview.otherModes));
        }
        if (preview.outOfRange > 0) {
            leftOut.add(resources.getString(R.string.import_out_of_range, preview.outOfRange));
        }
        if (preview.duplicates > 0) {
            leftOut.add(resources.getString(R.string.import_duplicates, preview.duplicates));
        }
        return leftOut.isEmpty() ? summary : summary + " " + resources.getString(R.string.import_left_out,
            String.join(resources.getString(R.string.list_separator), leftOut));
    }

    static String done(Resources resources, RepeaterImport.Preview preview) {
        String imported = imported(resources, preview);
        return preview.completed.isEmpty() ? resources.getString(R.string.imported, imported)
            : resources.getString(R.string.imported_and_completed, imported, preview.completed.size());
    }
}
