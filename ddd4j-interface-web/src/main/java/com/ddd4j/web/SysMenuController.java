package com.ddd4j.web;

import com.ddd4j.application.service.menu.SysMenuCommandService;
import com.ddd4j.application.service.menu.SysMenuQueryService;
import com.ddd4j.application.service.menu.dto.SysMenuCommand;
import com.ddd4j.application.service.menu.dto.SysMenuQuery;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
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

    private final SysMenuCommandService sysMenuCommandService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody Mono<SysMenuQuery> query) {
        return ApiResponse.validated(query, q -> sysMenuQueryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                        @RequestBody Mono<SysMenuQuery> query) {
        return ApiResponse.validated(query, q -> sysMenuQueryService.recycle(menuId, q));
    }

    @PostMapping("/all")
    public Mono<ApiResponse> all() {
        return ApiResponse.ok(sysMenuQueryService.queryByPermissions());
    }

    @PostMapping("/getMenuTreeWithoutPermission")
    public Mono<ApiResponse> getMenuTreeWithoutPermission(
            @RequestParam(value = "parentId", required = false) Long parentId) {
        return ApiResponse.ok(sysMenuQueryService.getMenuTreeWithoutPermission(parentId));
    }

    @PostMapping("/getMenuTreeWithPermission")
    public Mono<ApiResponse> getMenuTreeWithPermission() {
        return ApiResponse.ok(sysMenuQueryService.getMenuTreeWithPermission());
    }

    @PostMapping("/getByMenuId")
    public Mono<ApiResponse> getByMenuId(@RequestParam("menuId") Long id) {
        return ApiResponse.ok(sysMenuQueryService.queryByMenuId(id));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysMenuCommand command) {
        return ApiResponse.ok(sysMenuCommandService.create(command, menuId, "/sys/menu/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysMenuCommand command) {
        return ApiResponse.ok(sysMenuCommandService.update(command, menuId, "/sys/menu/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysMenuCommandService.delete(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysMenuCommandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysMenuCommandService.wipe(ids));
    }
}
