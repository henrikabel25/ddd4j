package com.ddd4j.web;

import com.ddd4j.application.service.fixture.view.dto.FixtureEndpointView;
import org.springframework.web.bind.annotation.RequestMapping;
import reactor.core.publisher.Mono;

@RequestMapping("/fixture/endpoint")
public class FixtureEndpointController {

    public Mono<FixtureEndpointView> detail() {
        return Mono.empty();
    }
}
