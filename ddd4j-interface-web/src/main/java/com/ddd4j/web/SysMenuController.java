package com.ddd4j.web;

import com.ddd4j.domain.menu.commands.SysMenuEventCommand;
import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.application.service.menu.SysMenuApplicationService;
import com.ddd4j.application.service.menu.SysMenuQueryService;
import com.ddd4j.application.service.menu.dto.SysMenuCommand;
import com.ddd4j.application.service.menu.dto.SysMenuQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/sys/menu")
public class SysMenuController {

    private final SysMenuQueryService sysMenuQueryService;

    private final SysMenuApplicationService sysMenuApplicationService;

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody Mono<SysMenuQuery> query) {
        return ApiResponse.validated(query, sysMenuQueryService::index);
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recycle(@RequestBody Mono<SysMenuQuery> query) {
        return ApiResponse.validated(query, sysMenuQueryService::recycle);
    }

    @PostMapping("/all")
    @Query
    public Mono<ApiResponse> all() {
        return ApiResponse.ok(sysMenuQueryService.queryByPermissions());
    }

    @PostMapping("/getMenuTreeWithoutPermission")
    @Query
    public Mono<ApiResponse> getMenuTreeWithoutPermission(
            @RequestParam(value = "parentId", required = false) Long parentId) {
        return ApiResponse.ok(sysMenuQueryService.getMenuTreeWithoutPermission(parentId));
    }

    @PostMapping("/getMenuTreeWithPermission")
    @Query
    public Mono<ApiResponse> getMenuTreeWithPermission() {
        return ApiResponse.ok(sysMenuQueryService.getMenuTreeWithPermission());
    }

    @PostMapping("/getByMenuId")
    @Query
    public Mono<ApiResponse> getByMenuId(@RequestParam("menuId") Long id) {
        return ApiResponse.ok(sysMenuQueryService.queryByMenuId(id));
    }

    @PostMapping("/create")
    @Command
    public Mono<ApiResponse> create(@RequestBody SysMenuEventCommand command) {
        return ApiResponse.ok(sysMenuApplicationService.create(command));
    }

    @PutMapping("/update")
    @Command
    public Mono<ApiResponse> update(@RequestBody SysMenuCommand command) {
        return ApiResponse.ok(sysMenuApplicationService.update(command));
    }

    @PostMapping("/delete")
    @Command
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysMenuApplicationService.delete(ids));
    }

    @PostMapping("/restore")
    @Command
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysMenuApplicationService.restore(ids));
    }

    @DeleteMapping("/wipe")
    @Command
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysMenuApplicationService.wipe(ids));
    }
}
