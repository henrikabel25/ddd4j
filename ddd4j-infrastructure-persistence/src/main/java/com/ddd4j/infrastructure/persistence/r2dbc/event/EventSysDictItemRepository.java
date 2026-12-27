package com.ddd4j.infrastructure.persistence.r2dbc.event;

import com.ddd4j.infrastructure.persistence.entity.event.EventSysDictItemEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface EventSysDictItemRepository extends ReactiveCrudRepository<EventSysDictItemEntity, Long> {

    Flux<EventSysDictItemEntity> findByEntityIdOrderBySequenceNoAsc(Long entityId);
}
