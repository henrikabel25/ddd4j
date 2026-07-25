package com.springddd.web;

import com.springddd.application.service.permissionRow.PermissionRowCommandService;
import com.springddd.application.service.permissionRow.PermissionRowQueryService;
import com.springddd.application.service.permissionRow.dto.PermissionRowCommand;
import com.springddd.application.service.permissionRow.dto.PermissionRowPageQuery;
import com.springddd.application.service.permissionRow.dto.PreviewQuery;
import com.springddd.application.service.permissionRow.dto.SaveRoleGrantsCommand;
import com.springddd.domain.util.ApiResponse;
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

    private final PermissionRowCommandService commandService;

    @PostMapping("/grantConsole")
    public Mono<ApiResponse> grantConsole(@RequestParam("roleId") Long roleId) {
        return ApiResponse.ok(queryService.grantConsole(roleId));
    }

    @PostMapping("/preview")
    public Mono<ApiResponse> preview(@RequestBody @Valid PreviewQuery query) {
        return ApiResponse.ok(queryService.preview(query));
    }

    @PostMapping("/saveByRole")
    public Mono<ApiResponse> saveByRole(@RequestBody @Valid SaveRoleGrantsCommand command) {
        return ApiResponse.ok(commandService.saveByRole(command));
    }

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestBody @Valid PermissionRowPageQuery query) {
        return ApiResponse.ok(queryService.index(query));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestBody @Valid PermissionRowPageQuery query) {
        return ApiResponse.ok(queryService.recycle(query));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestBody @Valid PermissionRowCommand command) {
        return ApiResponse.ok(commandService.create(command));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestBody @Valid PermissionRowCommand command) {
        return ApiResponse.ok(commandService.update(command));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.delete(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.wipe(ids));
    }
}
