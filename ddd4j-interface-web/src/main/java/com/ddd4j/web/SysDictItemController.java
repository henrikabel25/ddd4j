package com.ddd4j.web;

import com.ddd4j.application.service.dict.SysDictItemApplicationService;
import com.ddd4j.application.service.dict.SysDictItemQueryService;
import com.ddd4j.application.service.dict.dto.SysDictItemCommand;
import com.ddd4j.application.service.dict.dto.SysDictItemPageQuery;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.dict.commands.SysDictItemCreateCommand;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/dict/item")
@RequiredArgsConstructor
public class SysDictItemController {

    private final SysDictItemQueryService sysDictItemQueryService;

    private final SysDictItemApplicationService sysDictItemApplicationService;

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody @Validated Mono<SysDictItemPageQuery> query) {
        return ApiResponse.validated(query, sysDictItemQueryService::index);
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recycle(@RequestBody @Validated Mono<SysDictItemPageQuery> query) {
        return ApiResponse.validated(query, sysDictItemQueryService::recycle);
    }

    @PostMapping("/create")
    @Command
    public Mono<ApiResponse> create(@RequestBody SysDictItemCreateCommand command) {
        return ApiResponse.ok(sysDictItemApplicationService.create(command));
    }

    @PutMapping("/update")
    @Command
    public Mono<ApiResponse> update(@RequestBody SysDictItemCommand command) {
        return ApiResponse.ok(sysDictItemApplicationService.update(command));
    }

    @PostMapping("/delete")
    @Command
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictItemApplicationService.delete(ids));
    }

    @PostMapping("/restore")
    @Command
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictItemApplicationService.restore(ids));
    }

    @DeleteMapping("/wipe")
    @Command
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictItemApplicationService.wipe(ids));
    }
}
