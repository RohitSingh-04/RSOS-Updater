package com.rsos.rsosupdater.model;

public enum DownloadState {
    IDLE,
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    VERIFYING,
    INSTALLING,
    INSTALLED,
    FAILED,
    CANCELLED;

    public boolean isActiveDownload() {
        return this == QUEUED || this == DOWNLOADING;
    }

    public boolean isBusy() {
        return this == QUEUED || this == DOWNLOADING || this == VERIFYING || this == INSTALLING;
    }
}
