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

package com.vagell.kv4pht.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

/** Android-owned materialized APRS feed query and its UI settings. */
public final class AprsFeedRepository {
    /** As many packets as the list holds before it asks for more. */
    public static final int PAGE_SIZE = 500;

    /** Finds the newest packets that fit, see {@link AprsHistory#page}. */
    public interface Query {
        AprsHistory.Page page(AprsListFilter filter, String own, int limit);
    }

    private final Query query;
    private final Executor executor;
    private final Supplier<String> callsignSupplier;
    private final MutableLiveData<List<AprsFeedRow>> feed = new MutableLiveData<>();
    private volatile AprsListFilter filter = AprsListFilter.NONE;
    private volatile int limit = PAGE_SIZE;
    private volatile boolean hasMore;
    private boolean refreshPending;
    private boolean refreshDirty;

    public AprsFeedRepository(Query query, Executor executor, Supplier<String> callsignSupplier) {
        this.query = query;
        this.executor = executor;
        this.callsignSupplier = callsignSupplier;
        refresh();
    }

    public LiveData<List<AprsFeedRow>> getFeed() {
        return feed;
    }

    /** Whether older packets fit the filter than the feed holds. */
    public boolean hasMore() {
        return hasMore;
    }

    /** A new filter starts again with the newest page. */
    public void setFilter(AprsListFilter value) {
        if (!value.equals(filter)) {
            filter = value;
            limit = PAGE_SIZE;
        }
        refresh();
    }

    public void loadMore() {
        limit += PAGE_SIZE;
        refresh();
    }

    /** Reloads the Android-only UI projection after a repository mutation. */
    public void refresh() {
        synchronized (this) {
            refreshDirty = true;
            if (refreshPending) return;
            refreshPending = true;
        }
        enqueueRefresh();
    }

    private void enqueueRefresh() {
        try {
            executor.execute(this::reloadFeed);
        } catch (RejectedExecutionException ignored) {
            synchronized (this) {
                refreshPending = false;
            }
            // Service shutdown must not turn a committed database write into a reported failure.
        }
    }

    private void reloadFeed() {
        synchronized (this) {
            refreshDirty = false;
        }
        try {
            AprsHistory.Page page = query.page(filter, callsignSupplier.get(), limit);
            hasMore = page.hasMore;
            feed.postValue(page.rows);
        } finally {
            boolean reload;
            synchronized (this) {
                reload = refreshDirty;
                if (!reload) refreshPending = false;
            }
            // Yield to queued packet handling instead of looping over full-feed queries.
            if (reload) enqueueRefresh();
        }
    }
}
