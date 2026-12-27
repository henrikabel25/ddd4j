package com.ddd4j.domain.event;

import java.time.LocalDateTime;

public record SyncRecord(Long id, String eventTable, long eventId, int status, int retryCount,
                         String lastError, String note, boolean skipped, boolean corrected,
                         LocalDateTime createTime, LocalDateTime updateTime) {

    public static final int STATUS_UNPUBLISHED = 0;
    public static final int STATUS_PUBLISHED = 1;
    public static final int STATUS_RECEIVED = 2;
    public static final int STATUS_CONFIRMED = 3;
    public static final int STATUS_MANUAL = -1;
    public static final int STATUS_UPDATE_ZERO = -2;
}
