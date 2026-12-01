package com.rsos.rsosupdater.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class BulkUpdateState {
    public static class ItemResult {
        @NonNull
        public final String entryKey;
        @NonNull
        public final String appName;
        public final boolean finished;
        public final boolean success;
        @NonNull
        public final String statusMessage;

        public ItemResult(
                @NonNull String entryKey,
                @NonNull String appName,
                boolean finished,
                boolean success,
                @NonNull String statusMessage
        ) {
            this.entryKey = entryKey;
            this.appName = appName;
            this.finished = finished;
            this.success = success;
            this.statusMessage = statusMessage;
        }
    }

    public final boolean active;
    public final boolean finished;
    public final int totalCount;
    public final int completedCount;
    public final int successCount;
    public final int failedCount;
    @NonNull
    public final String currentStepMessage;
    @NonNull
    public final List<ItemResult> results;

    public BulkUpdateState(
            boolean active,
            boolean finished,
            int totalCount,
            int completedCount,
            int successCount,
            int failedCount,
            @NonNull String currentStepMessage,
            @NonNull List<ItemResult> results
    ) {
        this.active = active;
        this.finished = finished;
        this.totalCount = totalCount;
        this.completedCount = completedCount;
        this.successCount = successCount;
        this.failedCount = failedCount;
        this.currentStepMessage = currentStepMessage;
        this.results = Collections.unmodifiableList(new ArrayList<>(results));
    }

    @NonNull
    public static BulkUpdateState idle() {
        return new BulkUpdateState(false, false, 0, 0, 0, 0, "", Collections.emptyList());
    }

    public int getOverallPercent() {
        if (totalCount <= 0) return 0;
        return Math.max(0, Math.min(100, (completedCount * 100) / totalCount));
    }
}
