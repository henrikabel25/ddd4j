package com.ddd4j.web;

import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.application.service.permissionRow.PermissionRowApplicationService;
import com.ddd4j.application.service.permissionRow.PermissionRowQueryService;
import com.ddd4j.application.service.permissionRow.dto.PermissionRowCommand;
import com.ddd4j.application.service.permissionRow.dto.PermissionRowPageQuery;
import com.ddd4j.application.service.permissionRow.dto.PreviewQuery;
import com.ddd4j.application.service.permissionRow.dto.SaveRoleGrantsCommand;
import com.ddd4j.domain.util.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/permissionRow/permissionRow")
public class PermissionRowController {

    private final PermissionRowQueryService queryService;

    private final PermissionRowApplicationService commandService;

    @PostMapping("/grantConsole")
    @Query
    public Mono<ApiResponse> grantConsole(@RequestParam("roleId") Long roleId) {
        return ApiResponse.ok(queryService.grantConsole(roleId));
    }

    @PostMapping("/preview")
    @Query
    public Mono<ApiResponse> preview(@RequestBody @Valid PreviewQuery query) {
        return ApiResponse.ok(queryService.preview(query));
    }

    @PostMapping("/saveByRole")
    @Command
    public Mono<ApiResponse> saveByRole(@RequestBody @Valid SaveRoleGrantsCommand command) {
        return ApiResponse.ok(commandService.saveByRole(command));
    }

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody @Valid PermissionRowPageQuery query) {
        return ApiResponse.ok(queryService.index(query));
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recycle(@RequestBody @Valid PermissionRowPageQuery query) {
        return ApiResponse.ok(queryService.recycle(query));
    }

    @PostMapping("/create")
    @Command
    public Mono<ApiResponse> create(@RequestBody @Valid PermissionRowCommand command) {
        return ApiResponse.ok(commandService.create(command));
    }

    @PutMapping("/update")
    @Command
    public Mono<ApiResponse> update(@RequestBody @Valid PermissionRowCommand command) {
        return ApiResponse.ok(commandService.update(command));
    }

    @PostMapping("/delete")
    @Command
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.delete(ids));
    }

    @PostMapping("/restore")
    @Command
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    @Command
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.wipe(ids));
    }
}
