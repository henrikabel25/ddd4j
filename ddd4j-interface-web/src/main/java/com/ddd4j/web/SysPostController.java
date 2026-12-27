package com.ddd4j.web;

import com.ddd4j.application.service.post.SysPostApplicationService;
import com.ddd4j.application.service.post.SysPostQueryService;
import com.ddd4j.application.service.post.dto.SysPostCommand;
import com.ddd4j.application.service.post.dto.SysPostQuery;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.post.commands.SysPostCreateCommand;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/post")
@RequiredArgsConstructor
public class SysPostController {

    private final SysPostApplicationService sysPostApplicationService;

    private final SysPostQueryService sysPostQueryService;

    @PostMapping("/create")
    @Command
    public Mono<ApiResponse> create(@RequestBody SysPostCreateCommand command) {
        return ApiResponse.ok(sysPostApplicationService.create(command));
    }

    @PutMapping("/update")
    @Command
    public Mono<ApiResponse> update(@RequestBody SysPostCommand command) {
        return ApiResponse.ok(sysPostApplicationService.update(command));
    }

    @PostMapping("/delete")
    @Command
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysPostApplicationService.delete(ids));
    }

    @PostMapping("/restore")
    @Command
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysPostApplicationService.restore(ids));
    }

    @DeleteMapping("/wipe")
    @Command
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysPostApplicationService.wipe(ids));
    }

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody Mono<SysPostQuery> query) {
        return ApiResponse.validated(query, sysPostQueryService::index);
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recycle(@RequestBody Mono<SysPostQuery> query) {
        return ApiResponse.validated(query, sysPostQueryService::recycle);
    }

    @PostMapping("/tree")
    @Query
    public Mono<ApiResponse> tree() {
        return ApiResponse.ok(sysPostQueryService.postTree());
    }

    @PostMapping("/list")
    @Query
    public Mono<ApiResponse> list() {
        return ApiResponse.ok(sysPostQueryService.queryAllPost());
    }
}
