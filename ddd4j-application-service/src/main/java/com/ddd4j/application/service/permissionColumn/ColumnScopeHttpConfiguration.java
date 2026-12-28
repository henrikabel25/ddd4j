package com.ddd4j.application.service.permissionColumn;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.web.reactive.config.WebFluxConfigurer;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@RequiredArgsConstructor
public class ColumnScopeHttpConfiguration implements WebFluxConfigurer {

    private final JsonMapper jsonMapper;

    @Override
    public void configureHttpMessageCodecs(ServerCodecConfigurer configurer) {
        configurer.defaultCodecs().jacksonJsonEncoder(new ColumnScopeJsonEncoder(jsonMapper));
    }
}
