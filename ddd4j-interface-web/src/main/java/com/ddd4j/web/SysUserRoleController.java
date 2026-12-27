package com.ddd4j.web;

import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.application.service.user.SysUserRoleApplicationService;
import com.ddd4j.application.service.user.SysUserRoleQueryService;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/user")
@RequiredArgsConstructor
public class SysUserRoleController {

    private final SysUserRoleApplicationService sysUserRoleApplicationService;

    private final SysUserRoleQueryService sysUserRoleQueryService;

    @PostMapping("/queryRolesByUserId")
    @Query
    public Mono<ApiResponse> queryRolesByUserId(@RequestParam("userId") Long userId) {
        return ApiResponse.ok(sysUserRoleQueryService.queryLinkUserAndRole(userId));
    }

    @PostMapping("/linkUserAndRole")
    @Command
    public Mono<ApiResponse> linkUserAndRole(@RequestParam("userId") Long userId, @RequestParam("roleIds") List<Long> roleIds) {
        return ApiResponse.ok(sysUserRoleApplicationService.create(userId, roleIds));
    }

    @DeleteMapping("/wipeLinkUserAndRole")
    @Command
    public Mono<ApiResponse> wipeLinkUserAndRole(@RequestParam List<Long> ids) {
        return ApiResponse.ok(sysUserRoleApplicationService.wipe(ids));
    }
}
