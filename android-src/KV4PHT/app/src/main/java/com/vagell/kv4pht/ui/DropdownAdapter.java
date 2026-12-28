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
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Filter;

import androidx.annotation.NonNull;

import com.vagell.kv4pht.R;

import java.util.List;

/**
 * Offers every choice of a dropdown, also after the screen was recreated with one of them chosen,
 * which the filter of an {@link ArrayAdapter} would narrow the list to.
 */
final class DropdownAdapter extends ArrayAdapter<String> {
    private final List<String> items;

    private DropdownAdapter(Context context, List<String> items) {
        super(context, R.layout.dropdown_item, items);
        this.items = items;
    }

    static void set(AutoCompleteTextView view, List<String> items) {
        view.setAdapter(new DropdownAdapter(view.getContext(), items));
    }

    @NonNull
    @Override
    public Filter getFilter() {
        return new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                FilterResults results = new FilterResults();
                results.values = items;
                results.count = items.size();
                return results;
            }

            @Override
            protected void publishResults(CharSequence constraint, FilterResults results) {
                notifyDataSetChanged();
            }
        };
    }
}
