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
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.RecyclerView;

import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.memories.MemoryOrder;
import com.vagell.kv4pht.memories.MemoryRules;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class MemoriesAdapter extends RecyclerView.Adapter<MemoriesAdapter.MemoryViewHolder> {

    public List<ChannelMemory> memoriesList;
    private final List<ChannelMemory> allMemoriesList;
    private MemoryListener memoryListener;
    private String groupFilter = null;
    private boolean bandFilterEnabled = false;
    private float minRadioFreq = 0.0f;
    private float maxRadioFreq = 999.0f;
    private Runnable shownListener = () -> {};

    public interface MemoryListener {
        void onMemoryClick(ChannelMemory memory);
        void onMemoryDelete(ChannelMemory memory);
        void onMemoryEdit(ChannelMemory memory);
    }

    public MemoriesAdapter(MemoryListener listener) {
        this.memoriesList = new ArrayList<>();
        this.allMemoriesList = new ArrayList<>();
        this.memoryListener = listener;
    }

    @NonNull
    @Override
    public MemoryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext()).inflate(R.layout.memory_row, parent, false);
        return new MemoryViewHolder(itemView);
    }

    /** Called whenever the shown memories or those hidden by the band change. */
    public void setShownListener(Runnable shownListener) {
        this.shownListener = shownListener;
    }

    /** The memories of the shown group that the connected module does not receive. */
    public int hiddenCount() {
        int hidden = 0;
        for (ChannelMemory memory : allMemoriesList) {
            if (inGroup(memory) && bandFilterEnabled && !memoryFitsBand(memory)) {
                hidden++;
            }
        }
        return hidden;
    }

    private boolean inGroup(ChannelMemory memory) {
        return groupFilter == null || groupFilter.equals(memory.group);
    }

    public void setMemoriesList(List<ChannelMemory> memoriesList) {
        this.allMemoriesList.clear();
        if (memoriesList != null) {
            this.allMemoriesList.addAll(memoriesList);
        }
        applyFilters();
    }

    public void setGroupFilter(String groupFilter) {
        this.groupFilter = groupFilter;
        applyFilters();
    }

    public void clearBandFilter() {
        this.bandFilterEnabled = false;
        applyFilters();
    }

    public void setBandFilter(float minRadioFreq, float maxRadioFreq) {
        this.bandFilterEnabled = true;
        this.minRadioFreq = minRadioFreq;
        this.maxRadioFreq = maxRadioFreq;
        applyFilters();
    }

    private void applyFilters() {
        memoriesList = new ArrayList<>();
        for (ChannelMemory memory : allMemoriesList) {
            if (inGroup(memory) && (!bandFilterEnabled || memoryFitsBand(memory))) {
                memoriesList.add(memory);
            }
        }
        shownListener.run();
    }

    private boolean memoryFitsBand(ChannelMemory memory) {
        return MemoryRules.isReceivable(memory, minRadioFreq, maxRadioFreq);
    }

    public List<String> visibleGroups() {
        List<ChannelMemory> visible = new ArrayList<>();
        for (ChannelMemory memory : allMemoriesList) {
            if (!bandFilterEnabled || memoryFitsBand(memory)) {
                visible.add(memory);
            }
        }
        return MemoryOrder.groups(visible);
    }

    @Override
    public void onBindViewHolder(@NonNull MemoryViewHolder holder, int position) {
        ChannelMemory memory = memoriesList.get(position);

        holder.bind(memory);

        // Handle taps on the memory itself
        holder.itemView.setOnClickListener(v -> memoryListener.onMemoryClick(memory));

        // Handle taps on the memory's menu icon
        final View memoryMenuButton = holder.itemView.findViewById(R.id.memoryMenu);
        memoryMenuButton.setOnClickListener(v -> {
                Context themedContext = new ContextThemeWrapper(holder.itemView.getContext(), R.style.Custom_PopupMenu);
                PopupMenu memoryMenu = new PopupMenu(themedContext, memoryMenuButton);
                memoryMenu.inflate(R.menu.memory_row_menu);
                memoryMenu.setOnMenuItemClickListener(item -> {
                        String deleteTitle = themedContext.getString(R.string.delete);
                        String editTitle = themedContext.getString(R.string.edit);

                        if (item.getTitle().equals(deleteTitle)) {
                            memoryListener.onMemoryDelete(memory);
                        } else if (item.getTitle().equals(editTitle)) {
                            memoryListener.onMemoryEdit(memory);
                        }
                        return true;
                });
                memoryMenu.show();
        });
    }

    @Override
    public int getItemCount() {
        return memoriesList.size();
    }

    static class MemoryViewHolder extends RecyclerView.ViewHolder {
        /** From this font scale on, the comment makes way for the name and frequency. */
        private static final float LARGEST_TEXT = 1.5f;

        private final TextView textViewName;
        private final TextView textViewFrequency;
        private final TextView textViewComment;

        public MemoryViewHolder(@NonNull View itemView) {
            super(itemView);
            textViewName = itemView.findViewById(R.id.memoryName);
            textViewFrequency = itemView.findViewById(R.id.memoryFrequency);
            textViewComment = itemView.findViewById(R.id.memoryComment);
        }

        void bind(ChannelMemory memory) {
            Context context = itemView.getContext();
            textViewName.setText(memory.name);
            textViewFrequency.setText(memory.frequency);
            boolean showComment = !memory.comment.isEmpty()
                && context.getResources().getConfiguration().fontScale < LARGEST_TEXT;
            textViewComment.setText(memory.comment);
            textViewComment.setVisibility(showComment ? View.VISIBLE : View.GONE);

            boolean active = memory.isHighlighted();
            int color = ContextCompat.getColor(context, active ? R.color.primary : R.color.primary_deselected);
            textViewName.setTextColor(color);
            textViewFrequency.setTextColor(color);
            textViewComment.setTextColor(color);
            // A check mark besides the fill, so the active memory does not show by colour alone.
            textViewName.setCompoundDrawablesRelativeWithIntrinsicBounds(MemoryKinds.icon(memory.kind), 0,
                active ? R.drawable.ic_check : 0, 0);
            itemView.setBackgroundColor(ContextCompat.getColor(context,
                active ? R.color.primary_veryfaint : R.color.clear));
            itemView.setSelected(active);

            String spoken = context.getString(MemoryKinds.name(memory.kind)) + ", " + memory.name + ", "
                + context.getString(R.string.frequency_in_mhz, memory.frequency);
            itemView.setContentDescription(showComment ? spoken + ", " + memory.comment : spoken);
        }
    }
}
