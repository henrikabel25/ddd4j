package com.ddd4j.infrastructure.persistence.r2dbc.event;

import com.ddd4j.infrastructure.persistence.entity.event.EventSysDictEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface EventSysDictRepository extends ReactiveCrudRepository<EventSysDictEntity, Long> {

    Flux<EventSysDictEntity> findByEntityIdOrderBySequenceNoAsc(Long entityId);
}
