package com.ddd4j.infrastructure.persistence.r2dbc.event;

import com.ddd4j.infrastructure.persistence.entity.event.EventSysPostEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface EventSysPostRepository extends ReactiveCrudRepository<EventSysPostEntity, Long> {

    Flux<EventSysPostEntity> findByEntityIdOrderBySequenceNoAsc(Long entityId);
}
