package com.ddd4j.web;

import com.ddd4j.application.service.dict.SysDictApplicationService;
import com.ddd4j.application.service.dict.SysDictQueryService;
import com.ddd4j.application.service.dict.dto.SysDictCommand;
import com.ddd4j.application.service.dict.dto.SysDictPageQuery;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.dict.commands.SysDictCreateCommand;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/dict")
@RequiredArgsConstructor
public class SysDictController {

    private final SysDictApplicationService sysDictApplicationService;

    private final SysDictQueryService sysDictQueryService;

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody @Validated Mono<SysDictPageQuery> query) {
        return ApiResponse.validated(query, sysDictQueryService::index);
    }

    @PostMapping("/queryAll")
    @Query
    public Mono<ApiResponse> getAll() {
        return ApiResponse.ok(sysDictQueryService.queryAll());
    }

    @PostMapping("/queryItemByDictCode")
    @Query
    public Mono<ApiResponse> getItemByDictCode(@RequestParam("dictCode") String dictCode) {
        return ApiResponse.ok(sysDictQueryService.queryDictByCode(dictCode));
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recycle(@RequestBody @Validated Mono<SysDictPageQuery> query) {
        return ApiResponse.validated(query, sysDictQueryService::recycle);
    }

    @PostMapping("/getItemLabel")
    @Query
    public Mono<ApiResponse> getItemLabel(@RequestParam("dictCode") String dictCode, @RequestParam("itemValue") Integer itemValue) {
        return ApiResponse.ok(sysDictQueryService.queryItemLabelByDictCode(dictCode, itemValue));
    }

    @PostMapping("/create")
    @Command
    public Mono<ApiResponse> create(@RequestBody SysDictCreateCommand command) {
        return ApiResponse.ok(sysDictApplicationService.create(command));
    }

    @PutMapping("/update")
    @Command
    public Mono<ApiResponse> update(@RequestBody SysDictCommand command) {
        return ApiResponse.ok(sysDictApplicationService.update(command));
    }

    @PostMapping("/delete")
    @Command
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictApplicationService.delete(ids));
    }

    @DeleteMapping("/wipe")
    @Command
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictApplicationService.wipe(ids));
    }

    @PostMapping("/restore")
    @Command
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictApplicationService.restore(ids));
    }
}
