package com.ddd4j.web;

import com.ddd4j.application.service.user.SysUserCommandService;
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

    private final SysUserCommandService sysUserCommandService;

    private final SysUserQueryService sysUserQueryService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                       @RequestBody @Validated Mono<SysUserPageQuery> query) {
        return ApiResponse.validated(query, q -> sysUserQueryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recyclePage(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                        @RequestBody @Validated Mono<SysUserPageQuery> query) {
        return ApiResponse.validated(query, q -> sysUserQueryService.recycle(menuId, q));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                    @RequestBody SysUserCommand command) {
        return ApiResponse.ok(sysUserCommandService.createUser(command, menuId, "/sys/user/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                    @RequestBody SysUserCommand command) {
        return ApiResponse.ok(sysUserCommandService.updateUser(command, menuId, "/sys/user/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysUserCommandService.delete(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysUserCommandService.wipe(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysUserCommandService.restore(ids));
    }

    @PostMapping("/list")
    public Mono<ApiResponse> list() {
        return ApiResponse.ok(sysUserQueryService.queryAllUsers());
    }
}
