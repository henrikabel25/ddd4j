package com.ddd4j.worker;

import com.ddd4j.domain.event.EventPublisher;
import com.ddd4j.domain.event.EventTable;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class EventPublishScanTask implements SmartLifecycle {

    private static final Duration SCAN_INTERVAL = Duration.ofSeconds(1);

    private static final List<EventTable> EVENT_TABLES = List.of(EventTable.SYS_POST, EventTable.REQUEST_ID,
            EventTable.SYS_DICT, EventTable.SYS_DICT_ITEM, EventTable.SYS_USER, EventTable.SYS_USER_ROLE,
            EventTable.SYS_USER_POST, EventTable.SYS_ROLE, EventTable.SYS_MENU, EventTable.PERMISSION_ROW,
            EventTable.PERMISSION_SCOPE, EventTable.PERMISSION_COLUMN);

    private final EventPublisher eventPublisher;

    private volatile boolean running;

    private Disposable subscription;

    @Override
    public int getPhase() {
        return 0;
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        running = true;
        this.subscription = Flux.interval(SCAN_INTERVAL, Schedulers.boundedElastic())
                .onBackpressureDrop()
                .concatMap(tick -> Flux.fromIterable(EVENT_TABLES)
                        .concatMap(table -> eventPublisher.publishPending(table.eventTable())
                                .onErrorResume(error -> {
                                    log.warn("[EVENT-PUBLISHER] {} scan failed: {}",
                                            table.eventTable(), error.getMessage());
                                    return Mono.empty();
                                }))
                        .then())
                .subscribe();
        log.info("[EVENT-PUBLISHER] scan task started");
    }

    @Override
    public void stop() {
        running = false;
        if (subscription != null) {
            subscription.dispose();
            subscription = null;
        }
        log.info("[EVENT-PUBLISHER] scan task stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
