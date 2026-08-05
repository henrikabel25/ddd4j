package com.ddd4j.web;

import com.ddd4j.application.service.dept.SysDeptCommandService;
import com.ddd4j.application.service.dept.SysDeptQueryService;
import com.ddd4j.application.service.dept.dto.SysDeptCommand;
import com.ddd4j.application.service.dept.dto.SysDeptQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/dept")
@RequiredArgsConstructor
public class SysDeptController {

    private final SysDeptQueryService sysDeptQueryService;

    private final SysDeptCommandService sysDeptCommandService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                       @RequestBody @Validated Mono<SysDeptQuery> query) {
        return ApiResponse.validated(query, q -> sysDeptQueryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                        @RequestBody @Validated Mono<SysDeptQuery> query) {
        return ApiResponse.validated(query, q -> sysDeptQueryService.recycle(menuId, q));
    }

    @PostMapping("/tree")
    public Mono<ApiResponse> tree() {
        return ApiResponse.ok(sysDeptQueryService.deptTree());
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                    @RequestBody SysDeptCommand command) {
        return ApiResponse.ok(sysDeptCommandService.create(command, menuId, "/sys/dept/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestHeader(value = "X-Menu-Id", required = false) Long menuId,
                                    @RequestBody SysDeptCommand command) {
        return ApiResponse.ok(sysDeptCommandService.update(command, menuId, "/sys/dept/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDeptCommandService.delete(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDeptCommandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDeptCommandService.wipe(ids));
    }
}
