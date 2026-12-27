package com.ddd4j.web;

import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.util.ApiResponse;
import com.ddd4j.domain.util.IdTemp;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/sys/id")
public class IdController {

    @PostMapping("/generate")
    @Query
    public Mono<ApiResponse> generate() {
        return ApiResponse.ok(Mono.just(IdTemp.generateId()));
    }
}
