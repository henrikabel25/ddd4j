package com.ddd4j.web;

import com.ddd4j.application.service.gen.GenColumnBindCommandService;
import com.ddd4j.application.service.gen.GenColumnBindQueryService;
import com.ddd4j.application.service.gen.dto.GenColumnBindCommand;
import com.ddd4j.application.service.gen.dto.GenColumnBindPageQuery;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/gen/column/bind")
@RequiredArgsConstructor
public class GenColumnBindController {

    private final GenColumnBindQueryService queryService;

    private final GenColumnBindCommandService commandService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody @Validated Mono<GenColumnBindPageQuery> query) {
        return ApiResponse.validated(query, q -> queryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                        @RequestBody @Validated Mono<GenColumnBindPageQuery> query) {
        return ApiResponse.validated(query, q -> queryService.recycle(menuId, q));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenColumnBindCommand command) {
        return ApiResponse.ok(commandService.create(command, menuId, "/gen/column/bind/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenColumnBindCommand command) {
        return ApiResponse.ok(commandService.update(command, menuId, "/gen/column/bind/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.delete(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.wipe(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.restore(ids));
    }
}
