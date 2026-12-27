package com.ddd4j.web;


import com.ddd4j.domain.role.commands.SysRoleEventCommand;
import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.application.service.role.SysRoleApplicationService;
import com.ddd4j.application.service.role.SysRoleQueryService;
import com.ddd4j.application.service.role.dto.SysRoleCommand;
import com.ddd4j.application.service.role.dto.SysRolePageQuery;
import com.ddd4j.application.service.role.dto.SysRoleQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/role")
@RequiredArgsConstructor
public class SysRoleController {

    private final SysRoleApplicationService sysRoleApplicationService;

    private final SysRoleQueryService sysRoleQueryService;

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@Validated @RequestBody Mono<SysRolePageQuery> query) {
        return ApiResponse.validated(query, sysRoleQueryService::index);
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recycle(@Validated @RequestBody Mono<SysRolePageQuery> query) {
        return ApiResponse.validated(query, sysRoleQueryService::recycle);
    }

    @PostMapping("/all")
    @Query
    public Mono<ApiResponse> all() {
        return ApiResponse.ok(sysRoleQueryService.getAllRole());
    }

    @PostMapping("/create")
    @Command
    public Mono<ApiResponse> create(@RequestBody SysRoleEventCommand command) {
        return ApiResponse.ok(sysRoleApplicationService.createRole(command));
    }

    @PutMapping("/update")
    @Command
    public Mono<ApiResponse> update(@RequestBody SysRoleCommand command) {
        return ApiResponse.ok(sysRoleApplicationService.updateRole(command));
    }

    @PostMapping("/delete")
    @Command
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysRoleApplicationService.deleteRole(ids));
    }

    @PostMapping("/restore")
    @Command
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysRoleApplicationService.restore(ids));
    }

    @DeleteMapping("/wipe")
    @Command
    public Mono<ApiResponse> wipe(@RequestParam List<Long> ids) {
        return ApiResponse.ok(sysRoleApplicationService.wipe(ids));
    }
}
