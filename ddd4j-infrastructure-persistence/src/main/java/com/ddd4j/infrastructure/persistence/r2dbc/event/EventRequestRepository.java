package com.ddd4j.infrastructure.persistence.r2dbc.event;

import com.ddd4j.infrastructure.persistence.entity.event.EventRequestEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface EventRequestRepository extends ReactiveCrudRepository<EventRequestEntity, Long> {

    Flux<EventRequestEntity> findByEntityIdOrderBySequenceNoAsc(Long entityId);
}
