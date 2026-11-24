package com.ddd4j.web;

import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.application.service.post.SysPostCommandService;
import com.ddd4j.application.service.post.SysPostQueryService;
import com.ddd4j.application.service.post.dto.SysPostCommand;
import com.ddd4j.application.service.post.dto.SysPostQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/post")
@RequiredArgsConstructor
public class SysPostController {

    private final SysPostQueryService sysPostQueryService;

    private final SysPostCommandService sysPostCommandService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody Mono<SysPostQuery> query) {
        return ApiResponse.validated(query, q -> sysPostQueryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                        @RequestBody Mono<SysPostQuery> query) {
        return ApiResponse.validated(query, q -> sysPostQueryService.recycle(menuId, q));
    }

    @PostMapping("/tree")
    public Mono<ApiResponse> tree() {
        return ApiResponse.ok(sysPostQueryService.postTree());
    }

    @PostMapping("/list")
    public Mono<ApiResponse> list() {
        return ApiResponse.ok(sysPostQueryService.queryAllPost());
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysPostCommand command) {
        return ApiResponse.ok(sysPostCommandService.create(command, menuId, "/sys/post/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysPostCommand command) {
        return ApiResponse.ok(sysPostCommandService.update(command, menuId, "/sys/post/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysPostCommandService.delete(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysPostCommandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysPostCommandService.wipe(ids));
    }
}
