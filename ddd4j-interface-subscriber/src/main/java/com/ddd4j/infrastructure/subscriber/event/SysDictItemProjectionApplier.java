package com.ddd4j.infrastructure.subscriber.event;

import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.EventTypeMapping;
import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.dict.event.SysDictItemCreatedEvent;
import com.ddd4j.domain.dict.event.SysDictItemDeletedEvent;
import com.ddd4j.domain.dict.event.SysDictItemRestoredEvent;
import com.ddd4j.domain.dict.event.SysDictItemUpdatedEvent;
import com.ddd4j.domain.dict.event.SysDictItemWipedEvent;
import com.ddd4j.infrastructure.persistence.entity.event.EventSourcingJson;
import com.ddd4j.infrastructure.persistence.entity.event.EventSysDictItemEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class SysDictItemProjectionApplier {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final ReactiveTransactionManager transactionManager;

    public Mono<ApplyResult> apply(EventSysDictItemEntity entity) {
        return DataSourceRoute.read(Mono.defer(() -> applyOnce(entity))
                .as(TransactionalOperator.create(transactionManager)::transactional));
    }

    private Mono<ApplyResult> applyOnce(EventSysDictItemEntity entity) {
        Class<? extends DomainEvent> eventType = EventTypeMapping.getEventTypeClass(entity.getEventType());
        if (eventType == null) {
            return Mono.just(ApplyResult.unsupported("unknown event type " + entity.getEventType()));
        }
        DomainEvent event;
        try {
            event = EventSourcingJson.toObject(entity.getEventData(), eventType);
        } catch (EventSourcingException exception) {
            return Mono.just(ApplyResult.invalidData(exception.getMessage()));
        }

        String actor = entity.getCreateBy() != null ? entity.getCreateBy() : "system";
        LocalDateTime eventTime = entity.getEventTime() != null ? entity.getEventTime()
                : entity.getCreateTime() != null ? entity.getCreateTime() : LocalDateTime.now();

        if (event instanceof SysDictItemCreatedEvent created) {
            return create(entity.getEntityId(), created, actor, eventTime, entity.getCreateTime());
        }
        if (event instanceof SysDictItemUpdatedEvent updated) {
            return update(entity.getEntityId(), updated, actor, eventTime);
        }
        if (event instanceof SysDictItemDeletedEvent) {
            return changeDeleteStatus(entity.getEntityId(), true, actor, eventTime, false);
        }
        if (event instanceof SysDictItemRestoredEvent) {
            return changeDeleteStatus(entity.getEntityId(), false, actor, eventTime, true);
        }
        if (event instanceof SysDictItemWipedEvent) {
            return wipe(entity.getEntityId());
        }
        return Mono.just(ApplyResult.unsupported("unsupported event type " + entity.getEventType()));
    }

    private Mono<ApplyResult> create(long id, SysDictItemCreatedEvent event, String actor,
                                     LocalDateTime eventTime, LocalDateTime createTime) {
        return exists(id).flatMap(exists -> {
            if (exists) {
                return Mono.just(ApplyResult.ignored("create ignored, row exists id=" + id));
            }
            return query("""
                    insert into sys_dict_item (id, dict_id, item_label, item_value, sort_order,
                        item_status, delete_status, create_by, create_time, update_by, update_time, version)
                    values (:id, :dictId, :itemLabel, :itemValue, :sortOrder,
                        :itemStatus, :deleteStatus, :createBy, :createTime, :updateBy, :updateTime, 0)
                    """)
                    .bind("id", id)
                    .bind("dictId", event.getDictId())
                    .bind("itemLabel", event.getItemLabel())
                    .bind("itemValue", event.getItemValue())
                    .bind("sortOrder", event.getSortOrder())
                    .bind("itemStatus", event.getItemStatus())
                    .bind("deleteStatus", event.getDeleteStatus() != null && event.getDeleteStatus())
                    .bind("createBy", actor)
                    .bind("createTime", createTime != null ? createTime : eventTime)
                    .bind("updateBy", actor)
                    .bind("updateTime", eventTime)
                    .fetch().rowsUpdated()
                    .then(Mono.just(ApplyResult.applied("inserted id=" + id)));
        });
    }

    private Mono<ApplyResult> update(long id, SysDictItemUpdatedEvent event, String actor,
                                     LocalDateTime eventTime) {
        return exists(id).flatMap(exists -> {
            if (!exists) {
                return Mono.just(ApplyResult.missingRow("update zero rows id=" + id));
            }
            return query("""
                    update sys_dict_item set item_label = :itemLabel, item_value = :itemValue,
                        sort_order = :sortOrder, item_status = :itemStatus,
                        update_by = :updateBy, update_time = :updateTime, version = version + 1
                    where id = :id
                    """)
                    .bind("id", id)
                    .bind("itemLabel", event.getItemLabel())
                    .bind("itemValue", event.getItemValue())
                    .bind("sortOrder", event.getSortOrder())
                    .bind("itemStatus", event.getItemStatus())
                    .bind("updateBy", actor)
                    .bind("updateTime", eventTime)
                    .fetch().rowsUpdated()
                    .then(Mono.just(ApplyResult.applied("updated id=" + id)));
        });
    }

    private Mono<ApplyResult> changeDeleteStatus(long id, boolean deleteStatus, String actor,
                                                 LocalDateTime eventTime, boolean requireRow) {
        Mono<Boolean> check = requireRow ? exists(id) : Mono.just(true);
        return check.flatMap(exists -> {
            if (!exists) {
                return Mono.just(ApplyResult.missingRow(
                        (deleteStatus ? "delete" : "restore") + " zero rows id=" + id));
            }
            return query("""
                    update sys_dict_item set delete_status = :deleteStatus, update_by = :updateBy,
                        update_time = :updateTime, version = version + 1
                    where id = :id
                    """)
                    .bind("id", id)
                    .bind("deleteStatus", deleteStatus)
                    .bind("updateBy", actor)
                    .bind("updateTime", eventTime)
                    .fetch().rowsUpdated()
                    .then(Mono.just(ApplyResult.applied(
                            (deleteStatus ? "deleted" : "restored") + " id=" + id)));
        });
    }

    private Mono<ApplyResult> wipe(long id) {
        return query("delete from sys_dict_item where id = :id")
                .bind("id", id)
                .fetch().rowsUpdated()
                .then(Mono.just(ApplyResult.applied("wiped id=" + id)));
    }

    private Mono<Boolean> exists(long id) {
        return query("select count(*) as total from sys_dict_item where id = :id")
                .bind("id", id)
                .map((row, metadata) -> {
                    Object value = row.get("total");
                    return value instanceof Number number && number.longValue() > 0;
                })
                .one();
    }

    private DatabaseClient.GenericExecuteSpec query(String sql) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(sql);
    }

    public record ApplyResult(Type type, String detail) {

        public enum Type {
            APPLIED, IGNORED, MISSING_ROW, UNSUPPORTED, INVALID_DATA
        }

        public static ApplyResult applied(String detail) {
            return new ApplyResult(Type.APPLIED, detail);
        }

        public static ApplyResult ignored(String detail) {
            return new ApplyResult(Type.IGNORED, detail);
        }

        public static ApplyResult missingRow(String detail) {
            return new ApplyResult(Type.MISSING_ROW, detail);
        }

        public static ApplyResult unsupported(String detail) {
            return new ApplyResult(Type.UNSUPPORTED, detail);
        }

        public static ApplyResult invalidData(String detail) {
            return new ApplyResult(Type.INVALID_DATA, detail);
        }
    }
}
