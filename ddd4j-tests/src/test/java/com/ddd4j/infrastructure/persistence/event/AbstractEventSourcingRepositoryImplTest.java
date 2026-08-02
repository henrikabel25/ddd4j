package com.ddd4j.infrastructure.persistence.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.event.EventTypeMapping;
import com.ddd4j.domain.event.fixture.TestAggregateRoot;
import com.ddd4j.domain.event.fixture.TestCountChanged;
import com.ddd4j.domain.event.fixture.TestCreated;
import com.ddd4j.infrastructure.persistence.entity.event.EventSourcingEventEntity;
import com.ddd4j.infrastructure.persistence.entity.event.EventSourcingSnapshotEntity;
import com.ddd4j.infrastructure.persistence.event.buffer.EventSourcingEventBuffer;
import com.ddd4j.infrastructure.persistence.event.cache.EventSourcingSnapshotCache;
import com.ddd4j.infrastructure.persistence.r2dbc.event.EventSourcingEventRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.event.EventSourcingSnapshotRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class AbstractEventSourcingRepositoryImplTest {

    private EventSourcingEventBuffer eventBuffer;
    private EventSourcingEventRepository eventRepository;
    private EventSourcingSnapshotRepository snapshotRepository;
    private EventSourcingSnapshotCache snapshotCache;
    private EventSourcingJson eventSourcingJson;
    private TestEventSourcingRepository repository;

    @BeforeEach
    void setUp() {
        EventTypeMapping.clear();
        EventTypeMapping.register("TestCreated", TestCreated.class);
        EventTypeMapping.register("TestCountChanged", TestCountChanged.class);

        eventBuffer = Mockito.mock(EventSourcingEventBuffer.class);
        eventRepository = Mockito.mock(EventSourcingEventRepository.class);
        snapshotRepository = Mockito.mock(EventSourcingSnapshotRepository.class);
        snapshotCache = Mockito.mock(EventSourcingSnapshotCache.class);
        when(snapshotRepository.findByEntityId(anyString())).thenReturn(Mono.empty());
        when(snapshotCache.findByEntityId(anyString())).thenReturn(Mono.empty());
        eventSourcingJson = new EventSourcingJson(new ObjectMapper());
        repository = new TestEventSourcingRepository(
                eventBuffer, eventRepository, snapshotRepository, snapshotCache, eventSourcingJson);
    }

    @AfterEach
    void tearDown() {
        EventTypeMapping.clear();
    }

    @Test
    void saveShouldPersistEvents() {
        TestAggregateRoot aggregate = new TestAggregateRoot();
        aggregate.apply(TestCreated.of("1", "name1"));

        when(eventBuffer.submit(anyString(), anyString(), any(List.class), any(), anyString(), any()))
                .thenReturn(Mono.empty());

        StepVerifier.create(repository.save(aggregate))
                .verifyComplete();
    }

    @Test
    void loadShouldRebuildFromEvents() {
        EventSourcingEventEntity eventEntity = new EventSourcingEventEntity();
        eventEntity.setEventType("TestCreated");
        eventEntity.setEventData(eventSourcingJson.toJson(TestCreated.of("1", "name1")));
        eventEntity.setEventTime(LocalDateTime.now());

        when(snapshotCache.findByEntityId("1")).thenReturn(Mono.empty());
        when(eventRepository.findHistoryEvents("1")).thenReturn(Flux.just(eventEntity));

        StepVerifier.create(repository.load(new TestAggregateRoot.TestId("1")))
                .expectNextMatches(agg -> "1".equals(agg.getEntityId()) && "name1".equals(agg.getName()))
                .verifyComplete();
    }

    @Test
    void loadShouldRebuildFromSnapshotAndEvents() {
        TestAggregateRoot snapshotRoot = new TestAggregateRoot();
        snapshotRoot.setEntityId("1");
        snapshotRoot.setName("name1");
        snapshotRoot.setCount(3);

        EventSourcingSnapshotEntity snapshotEntity = new EventSourcingSnapshotEntity();
        snapshotEntity.setEntityData(eventSourcingJson.toJson(snapshotRoot));
        snapshotEntity.setEventTime(LocalDateTime.now().minusMinutes(1));

        EventSourcingEventEntity eventEntity = new EventSourcingEventEntity();
        eventEntity.setEventType("TestCountChanged");
        eventEntity.setEventData(eventSourcingJson.toJson(TestCountChanged.of("1", 5)));
        eventEntity.setEventTime(LocalDateTime.now());

        when(snapshotCache.findByEntityId("1")).thenReturn(Mono.just(snapshotEntity));
        when(eventRepository.findEventsAfter(anyString(), any())).thenReturn(Flux.just(eventEntity));

        StepVerifier.create(repository.load(new TestAggregateRoot.TestId("1")))
                .expectNextMatches(agg -> "name1".equals(agg.getName()) && Integer.valueOf(5).equals(agg.getCount()))
                .verifyComplete();
    }

    @Test
    void saveShouldGenerateSnapshotWhenThresholdExceeded() {
        TestAggregateRoot aggregate = new TestAggregateRoot();
        aggregate.apply(TestCreated.of("1", "name1"));
        for (int i = 0; i < 25; i++) {
            aggregate.changeCount(i);
        }
        aggregate.setTakeSnapshot(Boolean.TRUE);

        when(eventBuffer.submit(anyString(), anyString(), any(List.class), any(), anyString(), any()))
                .thenReturn(Mono.empty());

        StepVerifier.create(repository.save(aggregate))
                .verifyComplete();
    }

    @Test
    void saveShouldDoNothingWhenNoDomainEvents() {
        TestAggregateRoot aggregate = new TestAggregateRoot();
        aggregate.setEntityId("1");

        StepVerifier.create(repository.save(aggregate))
                .verifyComplete();
    }

    static class TestEventSourcingRepository
            extends AbstractEventSourcingRepositoryImpl<TestAggregateRoot.TestId, TestAggregateRoot> {

        TestEventSourcingRepository(EventSourcingEventBuffer eventBuffer,
                                    EventSourcingEventRepository eventRepository,
                                    EventSourcingSnapshotRepository snapshotRepository,
                                    EventSourcingSnapshotCache snapshotCache,
                                    EventSourcingJson eventSourcingJson) {
            super(eventBuffer, eventRepository, snapshotRepository, snapshotCache, eventSourcingJson);
        }

        @Override
        protected String aggregateType() {
            return "TestAggregate";
        }

        @Override
        protected TestAggregateRoot newAggregateRoot() {
            return new TestAggregateRoot();
        }

        @Override
        protected String entityId(TestAggregateRoot.TestId aggregateRootId) {
            return aggregateRootId.value();
        }

        @Override
        protected String entityIdFromAggregateRoot(TestAggregateRoot aggregateRoot) {
            return aggregateRoot.getEntityId();
        }

        @Override
        protected Class<TestAggregateRoot> aggregateClass() {
            return TestAggregateRoot.class;
        }
    }
}
