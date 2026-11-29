package com.ddd4j.application.service.fixture;

import com.ddd4j.application.service.fixture.view.dto.FixtureEndpointView;
import reactor.core.publisher.Mono;

public class FixtureEndpointQueryService {

    public Mono<Object> load() {
        return Mono.just(new FixtureEndpointView(1L, "fixture"));
    }
}
