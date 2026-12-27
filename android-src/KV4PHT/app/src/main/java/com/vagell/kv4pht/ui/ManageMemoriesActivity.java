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

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.memories.MemoryOrder;
import com.vagell.kv4pht.memories.MemoryStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** The groups and their memories: sorting, moving, deleting and renaming, and the imports. */
public class ManageMemoriesActivity extends AppCompatActivity {
    private static final String STATE_GROUP = "group";
    private static final String STATE_SELECTED = "selected";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private List<ChannelMemory> memories = new ArrayList<>();
    /** The opened group; null while the groups are shown. */
    private String group;
    /** The selected memory ids; null unless selecting. */
    private Set<Integer> selected;
    private final RowAdapter rows = new RowAdapter();
    private ItemTouchHelper dragging;
    private OnBackPressedCallback back;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (NewerDataActivity.blocks(this)) return;
        setContentView(R.layout.activity_manage_memories);
        if (savedInstanceState != null) {
            group = savedInstanceState.getString(STATE_GROUP);
            ArrayList<Integer> ids = savedInstanceState.getIntegerArrayList(STATE_SELECTED);
            selected = ids == null ? null : new HashSet<>(ids);
        }
        RecyclerView list = findViewById(R.id.manageList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new ConcatAdapter(rows, new FooterAdapter()));
        dragging = new ItemTouchHelper(new DragCallback());
        dragging.attachToRecyclerView(list);

        back = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() {
                stepBack();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, back);
        findViewById(R.id.manageBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        findViewById(R.id.manageMore).setOnClickListener(this::showGroupMenu);
        findViewById(R.id.selectionCancel).setOnClickListener(v -> endSelecting());
        findViewById(R.id.selectionMove).setOnClickListener(v -> askTarget(selectedMemories()));
        findViewById(R.id.selectionDelete).setOnClickListener(v -> askDelete(selectedMemories()));
    }

    @Override
    protected void onResume() {
        super.onResume();
        change(store -> { });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_GROUP, group);
        if (selected != null) {
            outState.putIntegerArrayList(STATE_SELECTED, new ArrayList<>(selected));
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    /** Changes the stored memories and shows them afterwards. */
    private void change(Consumer<MemoryStore> change) {
        executor.execute(() -> {
            AppDatabase database = AppDatabase.getInstance(getApplicationContext());
            MemoryStore store = new MemoryStore(database);
            // One transaction, also for a change that stores a setting besides the memories.
            database.runInTransaction(() -> change.accept(store));
            List<ChannelMemory> stored = store.all();
            runOnUiThread(() -> show(stored));
        });
    }

    void show(List<ChannelMemory> stored) {
        memories = stored;
        if (group != null && members(group).isEmpty()) {
            group = null;
            selected = null;
        }
        render();
    }

    @SuppressLint("NotifyDataSetChanged") // The whole list changes with the level and after a change.
    private void render() {
        TextView title = findViewById(R.id.manageTitle);
        if (selected != null) {
            title.setText(getString(R.string.selected_count, selected.size()));
        } else {
            title.setText(group == null ? getString(R.string.manage_memories) : titleOf(group));
        }
        findViewById(R.id.manageMore).setVisibility(group != null && selected == null ? View.VISIBLE : View.GONE);
        findViewById(R.id.selectionBar).setVisibility(selected != null ? View.VISIBLE : View.GONE);
        boolean any = selected != null && !selected.isEmpty();
        findViewById(R.id.selectionMove).setEnabled(any);
        findViewById(R.id.selectionDelete).setEnabled(any);
        back.setEnabled(group != null);

        rows.items.clear();
        if (group == null) {
            rows.items.addAll(MemoryOrder.blocks(memories));
        } else {
            rows.items.addAll(members(group));
        }
        rows.notifyDataSetChanged();
        RecyclerView list = findViewById(R.id.manageList);
        if (list.getAdapter() != null) {
            ((ConcatAdapter) list.getAdapter()).getAdapters().get(1).notifyDataSetChanged();
        }
    }

    private void stepBack() {
        if (selected != null) {
            endSelecting();
        } else {
            group = null;
            render();
        }
    }

    void open(String name) {
        group = name;
        render();
    }

    private void endSelecting() {
        selected = null;
        render();
    }

    private String titleOf(String name) {
        return name.isEmpty() ? getString(R.string.no_group) : name;
    }

    private List<ChannelMemory> members(String name) {
        List<ChannelMemory> members = new ArrayList<>();
        for (ChannelMemory memory : memories) {
            if (MemoryOrder.groupOf(memory).equals(name)) {
                members.add(memory);
            }
        }
        return members;
    }

    private List<ChannelMemory> selectedMemories() {
        List<ChannelMemory> chosen = new ArrayList<>();
        for (ChannelMemory memory : memories) {
            if (selected != null && selected.contains(memory.memoryId)) {
                chosen.add(memory);
            }
        }
        return chosen;
    }

    private void showGroupMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        addItem(menu.getMenu(), R.string.select_memories, () -> {
            selected = new HashSet<>();
            render();
        });
        addItem(menu.getMenu(), R.string.new_memory, () -> openForm(null));
        if (!group.isEmpty()) {
            addItem(menu.getMenu(), R.string.rename_group, () -> askName(R.string.rename_group, group, this::rename));
            addItem(menu.getMenu(), R.string.delete_group, () -> askDeleteGroup(group));
        }
        menu.show();
    }

    private static void addItem(Menu menu, int title, Runnable action) {
        menu.add(title).setOnMenuItemClickListener(item -> {
            action.run();
            return true;
        });
    }

    private void openForm(@Nullable ChannelMemory memory) {
        Intent intent = new Intent(this, AddEditMemoryActivity.class);
        intent.putExtra("requestCode",
            memory == null ? MainActivity.REQUEST_ADD_MEMORY : MainActivity.REQUEST_EDIT_MEMORY);
        if (memory == null) {
            intent.putExtra(AddEditMemoryActivity.EXTRA_GROUP, group == null ? "" : group);
        } else {
            intent.putExtra("memoryId", memory.memoryId);
        }
        startActivity(intent);
    }

    private void askName(int title, String current, Consumer<String> done) {
        View content = getLayoutInflater().inflate(R.layout.dialog_group_name, null);
        EditText name = content.findViewById(R.id.dialogGroupName);
        name.setText(current);
        new MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(content)
            .setNegativeButton(R.string.cancel_display, null)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                String entered = name.getText().toString().trim();
                if (!entered.isEmpty()) {
                    done.accept(entered);
                }
            })
            .show();
    }

    private void rename(String newName) {
        String old = group;
        group = newName;
        change(store -> {
            store.renameGroup(old, newName);
            AppDatabase database = AppDatabase.getInstance(getApplicationContext());
            AppSetting shown = database.appSettingDao().getByName(AppSetting.SETTING_LAST_GROUP);
            if (shown != null && old.equals(shown.value)) {
                database.saveAppSetting(AppSetting.SETTING_LAST_GROUP, newName);
            }
        });
    }

    private void askDeleteGroup(String name) {
        new MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.delete_group_title, titleOf(name)))
            .setPositiveButton(R.string.delete_group_memories,
                (dialog, which) -> change(store -> store.deleteGroup(name, false)))
            .setNegativeButton(R.string.keep_group_memories,
                (dialog, which) -> change(store -> store.deleteGroup(name, true)))
            .setNeutralButton(R.string.cancel_display, null)
            .show();
    }

    private void askDelete(List<ChannelMemory> doomed) {
        if (doomed.isEmpty()) {
            return;
        }
        String title = doomed.size() == 1 ? getString(R.string.delete_memory_title, doomed.get(0).name)
            : getString(R.string.delete_memory_title, getString(R.string.selected_count, doomed.size()));
        new MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setNegativeButton(R.string.cancel_display, null)
            .setPositiveButton(R.string.delete, (dialog, which) -> {
                selected = null;
                change(store -> store.delete(doomed));
            })
            .show();
    }

    /** Asks for the group the memories move to. */
    private void askTarget(List<ChannelMemory> moving) {
        if (moving.isEmpty()) {
            return;
        }
        List<String> targets = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (!group.isEmpty()) {
            targets.add("");
            labels.add(getString(R.string.no_group));
        }
        for (String name : MemoryOrder.groups(memories)) {
            if (!name.equals(group)) {
                targets.add(name);
                labels.add(name);
            }
        }
        labels.add(getString(R.string.new_group_choice));
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.move_to_group)
            .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                if (which < targets.size()) {
                    move(moving, targets.get(which));
                } else {
                    askName(R.string.new_group, "", name -> move(moving, name));
                }
            })
            .show();
    }

    private void move(List<ChannelMemory> moving, String target) {
        selected = null;
        change(store -> store.move(moving, target));
    }

    /** Moves a row one or more places and stores the new order. */
    private void reorder(int from, int to) {
        if (from < 0 || to < 0 || from >= rows.items.size() || to >= rows.items.size() || from == to) {
            return;
        }
        List<Integer> ids = group == null
            ? MemoryOrder.movingGroup(MemoryOrder.blocks(memories), from, to)
            : MemoryOrder.movingMemory(MemoryOrder.blocks(memories), group, from, to);
        change(store -> store.reorder(ids));
    }

    private final class RowHolder extends RecyclerView.ViewHolder {
        private final ImageView handle;
        private final CheckBox check;
        private final ImageView kind;
        private final TextView title;
        private final TextView subtitle;
        private final View menu;

        RowHolder(View view) {
            super(view);
            handle = view.findViewById(R.id.rowHandle);
            check = view.findViewById(R.id.rowCheck);
            kind = view.findViewById(R.id.rowKind);
            title = view.findViewById(R.id.rowTitle);
            subtitle = view.findViewById(R.id.rowSubtitle);
            menu = view.findViewById(R.id.rowMenu);
        }

        @SuppressLint("ClickableViewAccessibility") // TalkBack moves rows with the actions of the row.
        void bind(Object item) {
            boolean selecting = selected != null;
            handle.setVisibility(selecting ? View.GONE : View.VISIBLE);
            menu.setVisibility(selecting ? View.GONE : View.VISIBLE);
            check.setVisibility(selecting ? View.VISIBLE : View.GONE);
            handle.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    dragging.startDrag(this);
                }
                return false;
            });
            String name;
            if (item instanceof MemoryOrder.Block) {
                MemoryOrder.Block block = (MemoryOrder.Block) item;
                name = titleOf(block.name);
                kind.setVisibility(View.GONE);
                subtitle.setText(Integer.toString(block.memories.size()));
                itemView.setContentDescription(name + ", " + block.memories.size());
                itemView.setOnClickListener(v -> open(block.name));
            } else {
                ChannelMemory memory = (ChannelMemory) item;
                name = memory.name;
                kind.setVisibility(View.VISIBLE);
                kind.setImageResource(MemoryKinds.icon(memory.kind));
                String frequency = getString(R.string.frequency_in_mhz, memory.frequency);
                subtitle.setText(frequency);
                itemView.setContentDescription(
                    getString(MemoryKinds.name(memory.kind)) + ", " + name + ", " + frequency);
                check.setChecked(selecting && selected.contains(memory.memoryId));
                itemView.setOnClickListener(v -> {
                    if (selected == null) {
                        openForm(memory);
                        return;
                    }
                    if (!selected.remove(memory.memoryId)) {
                        selected.add(memory.memoryId);
                    }
                    render();
                });
            }
            title.setText(name);
            ViewCompat.setStateDescription(itemView, check.isChecked() && selecting
                ? getString(R.string.selected_count, 1) : null);
            menu.setContentDescription(getString(R.string.actions_for, name));
            menu.setOnClickListener(v -> showRowMenu(v, item, getBindingAdapterPosition()));
            addMoveActions(selecting);
        }

        /** Sorting without dragging, for TalkBack and switch access. */
        private void addMoveActions(boolean selecting) {
            if (selecting) {
                return;
            }
            ViewCompat.addAccessibilityAction(itemView, getString(R.string.move_up), (view, arguments) -> {
                reorder(getBindingAdapterPosition(), getBindingAdapterPosition() - 1);
                return true;
            });
            ViewCompat.addAccessibilityAction(itemView, getString(R.string.move_down), (view, arguments) -> {
                reorder(getBindingAdapterPosition(), getBindingAdapterPosition() + 1);
                return true;
            });
        }
    }

    private void showRowMenu(View anchor, Object item, int position) {
        PopupMenu menu = new PopupMenu(this, anchor);
        ChannelMemory memory = item instanceof ChannelMemory ? (ChannelMemory) item : null;
        if (memory != null) {
            addItem(menu.getMenu(), R.string.edit, () -> openForm(memory));
        }
        if (position > 0) {
            addItem(menu.getMenu(), R.string.move_up, () -> reorder(position, position - 1));
        }
        if (position < rows.items.size() - 1) {
            addItem(menu.getMenu(), R.string.move_down, () -> reorder(position, position + 1));
        }
        if (memory != null) {
            addItem(menu.getMenu(), R.string.move_to_group,
                () -> askTarget(Collections.singletonList(memory)));
            addItem(menu.getMenu(), R.string.delete, () -> askDelete(Collections.singletonList(memory)));
        } else {
            String name = ((MemoryOrder.Block) item).name;
            if (!name.isEmpty()) {
                addItem(menu.getMenu(), R.string.rename_group, () -> askName(R.string.rename_group, name,
                    newName -> {
                        group = name;
                        rename(newName);
                        group = null;
                    }));
                addItem(menu.getMenu(), R.string.delete_group, () -> askDeleteGroup(name));
            }
        }
        menu.show();
    }

    private final class RowAdapter extends RecyclerView.Adapter<RowHolder> {
        final List<Object> items = new ArrayList<>();

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RowHolder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.manage_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder holder, int position) {
            holder.bind(items.get(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    /** The buttons below the groups, which scroll with them so that large text fits. */
    private final class FooterAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.manage_footer, parent, false);
            view.findViewById(R.id.manageNewMemory).setOnClickListener(v -> openForm(null));
            view.findViewById(R.id.manageNewGroup).setOnClickListener(
                v -> askName(R.string.new_group, "", name -> {
                    Intent intent = new Intent(ManageMemoriesActivity.this, AddEditMemoryActivity.class);
                    // A group exists as long as it has a memory: start with its first one.
                    intent.putExtra(AddEditMemoryActivity.EXTRA_GROUP, name);
                    startActivity(intent);
                }));
            view.findViewById(R.id.manageImportRepeaterBook).setOnClickListener(
                v -> startActivity(ImportMemoriesActivity.intent(ManageMemoriesActivity.this, false)));
            view.findViewById(R.id.manageImportDarc).setOnClickListener(
                v -> startActivity(ImportMemoriesActivity.intent(ManageMemoriesActivity.this, true)));
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            TextView hint = holder.itemView.findViewById(R.id.manageHint);
            hint.setText(memories.isEmpty() ? R.string.no_memories_yet : R.string.manage_memories_help);
        }

        @Override
        public int getItemCount() {
            return group == null ? 1 : 0;
        }
    }

    private final class DragCallback extends ItemTouchHelper.Callback {
        private int from = RecyclerView.NO_POSITION;
        private int to = RecyclerView.NO_POSITION;

        @Override
        public boolean isLongPressDragEnabled() {
            return false;
        }

        @Override
        public int getMovementFlags(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder) {
            return holder instanceof RowHolder
                ? makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) : 0;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder dragged,
                              @NonNull RecyclerView.ViewHolder target) {
            if (!(target instanceof RowHolder)) {
                return false;
            }
            int start = dragged.getBindingAdapterPosition();
            int end = target.getBindingAdapterPosition();
            if (from == RecyclerView.NO_POSITION) {
                from = start;
            }
            to = end;
            rows.items.add(end, rows.items.remove(start));
            rows.notifyItemMoved(start, end);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
            // Rows are not swiped away.
        }

        @Override
        public void clearView(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder) {
            super.clearView(list, holder);
            if (from != RecyclerView.NO_POSITION) {
                reorder(from, to);
            }
            from = RecyclerView.NO_POSITION;
            to = RecyclerView.NO_POSITION;
        }
    }
}
