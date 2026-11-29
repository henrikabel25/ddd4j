package com.ddd4j.web;

import com.ddd4j.application.service.fixture.FixtureEndpointQueryService;
import org.springframework.web.bind.annotation.RequestMapping;

@RequestMapping("/fixture/convention")
public class FixtureConventionController {

    private FixtureEndpointQueryService fixtureEndpointQueryService;
}
