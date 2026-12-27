package com.ddd4j.web;

import com.ddd4j.domain.user.commands.SysUserEventCommand;
import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.application.service.user.SysUserApplicationService;
import com.ddd4j.application.service.user.SysUserQueryService;
import com.ddd4j.application.service.user.dto.SysUserCommand;
import com.ddd4j.application.service.user.dto.SysUserPageQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/user")
@RequiredArgsConstructor
public class SysUserController {

    private final SysUserApplicationService sysUserApplicationService;

    private final SysUserQueryService sysUserQueryService;

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody @Validated Mono<SysUserPageQuery> query) {
        return ApiResponse.validated(query, sysUserQueryService::index);
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recyclePage(@RequestBody @Validated Mono<SysUserPageQuery> query) {
        return ApiResponse.validated(query, sysUserQueryService::recycle);
    }

    @PostMapping("/create")
    @Command
    public Mono<ApiResponse> create(@RequestBody SysUserEventCommand command) {
        return ApiResponse.ok(sysUserApplicationService.createUser(command));
    }

    @PutMapping("/update")
    @Command
    public Mono<ApiResponse> update(@RequestBody SysUserCommand command) {
        return ApiResponse.ok(sysUserApplicationService.updateUser(command));
    }

    @PostMapping("/delete")
    @Command
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysUserApplicationService.delete(ids));
    }

    @DeleteMapping("/wipe")
    @Command
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysUserApplicationService.wipe(ids));
    }

    @PostMapping("/restore")
    @Command
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysUserApplicationService.restore(ids));
    }

    @PostMapping("/list")
    @Query
    public Mono<ApiResponse> list() {
        return ApiResponse.ok(sysUserQueryService.queryAllUsers());
    }
}
