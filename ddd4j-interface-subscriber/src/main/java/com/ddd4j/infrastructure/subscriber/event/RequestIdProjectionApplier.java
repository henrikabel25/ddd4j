package com.ddd4j.infrastructure.subscriber.event;

import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.infrastructure.persistence.entity.event.EventRequestEntity;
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
public class RequestIdProjectionApplier {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final ReactiveTransactionManager transactionManager;

    public Mono<Void> apply(EventRequestEntity entity) {
        return DataSourceRoute.read(Mono.defer(() -> applyOnce(entity))
                .as(TransactionalOperator.create(transactionManager)::transactional));
    }

    private Mono<Void> applyOnce(EventRequestEntity entity) {
        DatabaseClient.GenericExecuteSpec spec = r2dbcEntityTemplate.getDatabaseClient().sql("""
                insert ignore into event_request (event_id, entity_id, event_data, event_time, event_type,
                    sequence_no, delete_status, create_by, create_time, update_by, update_time, version)
                values (:eventId, :entityId, :eventData, :eventTime, :eventType,
                    :sequenceNo, :deleteStatus, :createBy, :createTime, :updateBy, :updateTime, :version)
                """)
                .bind("eventId", entity.getEventId())
                .bind("entityId", entity.getEntityId())
                .bind("eventData", entity.getEventData())
                .bind("eventTime", entity.getEventTime())
                .bind("eventType", entity.getEventType())
                .bind("sequenceNo", entity.getSequenceNo())
                .bind("deleteStatus", Boolean.TRUE.equals(entity.getDeleteStatus()))
                .bind("version", entity.getVersion() == null ? 0 : entity.getVersion());
        spec = bindNullable(spec, "createBy", entity.getCreateBy(), String.class);
        spec = bindNullable(spec, "createTime", entity.getCreateTime(), LocalDateTime.class);
        spec = bindNullable(spec, "updateBy", entity.getUpdateBy(), String.class);
        spec = bindNullable(spec, "updateTime", entity.getUpdateTime(), LocalDateTime.class);
        return spec.fetch().rowsUpdated().then();
    }

    private <T> DatabaseClient.GenericExecuteSpec bindNullable(DatabaseClient.GenericExecuteSpec spec,
                                                                String name, T value, Class<T> type) {
        return value == null ? spec.bindNull(name, type) : spec.bind(name, value);
    }
}
