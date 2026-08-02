package com.ddd4j.web;

import com.ddd4j.application.service.gen.GenTableInfoCommandService;
import com.ddd4j.application.service.gen.GenTableInfoQueryService;
import com.ddd4j.application.service.gen.dto.GenTableInfoPageQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/gen/table")
@RequiredArgsConstructor
public class GenTableController {

    private final GenTableInfoQueryService genTableInfoQueryService;

    private final GenTableInfoCommandService genTableInfoCommandService;

    @PostMapping("/index")
    public Mono<ApiResponse> tableIndex(@RequestBody @Validated Mono<GenTableInfoPageQuery> query) {
        return query.flatMap(genTableInfoQueryService::index)
                .map(ApiResponse::success)
                .defaultIfEmpty(ApiResponse.empty());
    }

    @PostMapping("/preview")
    public Mono<ApiResponse> preview() {
        return ApiResponse.ok(genTableInfoQueryService.preview());
    }

    @GetMapping("/download")
    public Mono<ResponseEntity<Resource>> download() {
        return genTableInfoCommandService.download();
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe() {
        return ApiResponse.ok(genTableInfoCommandService.wipe());
    }

    @PostMapping("/generate")
    public Mono<ApiResponse> generate(
            @RequestParam("tableName") String tableName) {
        return ApiResponse.ok(genTableInfoCommandService.generate(tableName));
    }

}
