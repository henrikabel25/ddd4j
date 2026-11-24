package com.ddd4j.web;


import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.application.service.role.SysRoleCommandService;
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

    private final SysRoleCommandService sysRoleCommandService;

    private final SysRoleQueryService sysRoleQueryService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @Validated @RequestBody Mono<SysRolePageQuery> query) {
        return ApiResponse.validated(query, q -> sysRoleQueryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                         @Validated @RequestBody Mono<SysRolePageQuery> query) {
        return ApiResponse.validated(query, q -> sysRoleQueryService.recycle(menuId, q));
    }

    @PostMapping("/all")
    public Mono<ApiResponse> all() {
        return ApiResponse.ok(sysRoleQueryService.getAllRole());
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysRoleCommand command) {
        return ApiResponse.ok(sysRoleCommandService.createRole(command, menuId, "/sys/role/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysRoleCommand command) {
        return ApiResponse.ok(sysRoleCommandService.updateRole(command, menuId, "/sys/role/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysRoleCommandService.deleteRole(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysRoleCommandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam List<Long> ids) {
        return ApiResponse.ok(sysRoleCommandService.wipe(ids));
    }
}
