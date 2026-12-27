package com.ddd4j.infrastructure.persistence.event;

import com.ddd4j.domain.event.EventTable;
import com.ddd4j.domain.event.RecordStore;
import com.ddd4j.infrastructure.persistence.entity.event.StoredEventEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class GenericEventStore {

    private static final Set<String> ALLOWED_TABLES = Set.of(
            EventTable.SYS_USER.eventTable(),
            EventTable.SYS_USER_ROLE.eventTable(),
            EventTable.SYS_USER_POST.eventTable(),
            EventTable.SYS_ROLE.eventTable(),
            EventTable.SYS_MENU.eventTable(),
            EventTable.PERMISSION_ROW.eventTable(),
            EventTable.PERMISSION_SCOPE.eventTable(),
            EventTable.PERMISSION_COLUMN.eventTable()
    );

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final RecordStore recordStore;

    public Flux<StoredEventEntity> findByEntityId(String eventTable, Long entityId) {
        String table = requireTable(eventTable);
        return client("select event_id, entity_id, event_data, event_time, event_type, sequence_no, "
                + "delete_status, create_by, create_time, update_by, update_time, version "
                + "from " + table + " where entity_id = :entityId order by sequence_no asc")
                .bind("entityId", entityId)
                .map((row, metadata) -> mapRow(row))
                .all();
    }

    public Mono<StoredEventEntity> findByEventId(String eventTable, Long eventId) {
        String table = requireTable(eventTable);
        return client("select event_id, entity_id, event_data, event_time, event_type, sequence_no, "
                + "delete_status, create_by, create_time, update_by, update_time, version "
                + "from " + table + " where event_id = :eventId")
                .bind("eventId", eventId)
                .map((row, metadata) -> mapRow(row))
                .one();
    }

    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> append(String eventTable, List<StoredEventEntity> entities) {
        return appendInternal(eventTable, entities, Mono.empty());
    }

    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> append(String eventTable, List<StoredEventEntity> entities, Mono<Void> afterAppend) {
        return appendInternal(eventTable, entities, afterAppend);
    }

    private Mono<Void> appendInternal(String eventTable, List<StoredEventEntity> entities,
                                      Mono<Void> afterAppend) {
        String table = requireTable(eventTable);
        Mono<Void> sync = afterAppend == null ? Mono.empty() : afterAppend;
        return Flux.fromIterable(entities)
                .concatMap(entity -> client("insert into " + table
                        + " (event_id, entity_id, event_data, event_time, event_type, sequence_no, "
                        + "delete_status, create_by, create_time, update_by, update_time, version) "
                        + "values (:eventId, :entityId, :eventData, :eventTime, :eventType, :sequenceNo, "
                        + ":deleteStatus, :createBy, :createTime, :updateBy, :updateTime, :version)")
                        .bind("eventId", entity.getEventId())
                        .bind("entityId", entity.getEntityId())
                        .bind("eventData", entity.getEventData())
                        .bind("eventTime", entity.getEventTime())
                        .bind("eventType", entity.getEventType())
                        .bind("sequenceNo", entity.getSequenceNo())
                        .bind("deleteStatus", entity.getDeleteStatus())
                        .bind("createBy", entity.getCreateBy())
                        .bind("createTime", entity.getCreateTime())
                        .bind("updateBy", entity.getUpdateBy())
                        .bind("updateTime", entity.getUpdateTime())
                        .bind("version", entity.getVersion())
                        .fetch().rowsUpdated()
                        .then())
                .then(Flux.fromIterable(entities)
                        .concatMap(entity -> recordStore.append(eventTable, entity.getEventId()))
                        .then())
                .then(sync);
    }

    private DatabaseClient.GenericExecuteSpec client(String sql) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(sql);
    }

    private StoredEventEntity mapRow(io.r2dbc.spi.Row row) {
        StoredEventEntity entity = new StoredEventEntity();
        entity.setEventId(row.get("event_id", Long.class));
        entity.setEntityId(row.get("entity_id", Long.class));
        entity.setEventData(row.get("event_data", String.class));
        entity.setEventTime(row.get("event_time", LocalDateTime.class));
        entity.setEventType(row.get("event_type", String.class));
        entity.setSequenceNo(row.get("sequence_no", Long.class));
        entity.setDeleteStatus(row.get("delete_status", Boolean.class));
        entity.setCreateBy(row.get("create_by", String.class));
        entity.setCreateTime(row.get("create_time", LocalDateTime.class));
        entity.setUpdateBy(row.get("update_by", String.class));
        entity.setUpdateTime(row.get("update_time", LocalDateTime.class));
        entity.setVersion(row.get("version", Integer.class));
        return entity;
    }

    private String requireTable(String table) {
        if (!ALLOWED_TABLES.contains(table)) {
            throw new IllegalArgumentException("Unknown event table: " + table);
        }
        return table;
    }
}
