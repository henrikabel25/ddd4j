package com.ddd4j.infrastructure.persistence.event.buffer;

import com.ddd4j.domain.event.DomainEvent;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Data
public class SaveEntry {
    private String entityId;
    private String aggregateType;
    private List<DomainEvent> events;
    private String snapshotJson;
    private String lastEventId;
    private LocalDateTime lastEventTime;
    private CompletableFuture<Void> future;
}
