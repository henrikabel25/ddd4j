package com.ddd4j.web;

import com.ddd4j.application.service.request.RequestIdQueryService;
import com.ddd4j.application.service.request.dto.RequestIdQuery;
import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/event/requestId")
@RequiredArgsConstructor
public class RequestIdController {

    private final RequestIdQueryService requestIdQueryService;

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody(required = false) RequestIdQuery query) {
        return ApiResponse.ok(requestIdQueryService.index(query));
    }
}
