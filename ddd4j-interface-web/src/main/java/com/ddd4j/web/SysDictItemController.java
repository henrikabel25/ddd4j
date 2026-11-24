package com.ddd4j.web;

import com.ddd4j.application.service.dict.SysDictItemCommandService;
import com.ddd4j.application.service.dict.SysDictItemQueryService;
import com.ddd4j.application.service.dict.dto.SysDictItemCommand;
import com.ddd4j.application.service.dict.dto.SysDictItemPageQuery;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/dict/item")
@RequiredArgsConstructor
public class SysDictItemController {

    private final SysDictItemQueryService sysDictItemQueryService;

    private final SysDictItemCommandService sysDictItemCommandService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody @Validated Mono<SysDictItemPageQuery> query) {
        return ApiResponse.validated(query, q -> sysDictItemQueryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                        @RequestBody @Validated Mono<SysDictItemPageQuery> query) {
        return ApiResponse.validated(query, q -> sysDictItemQueryService.recycle(menuId, q));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysDictItemCommand command) {
        return ApiResponse.ok(sysDictItemCommandService.create(command, menuId, "/sys/dict/item/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysDictItemCommand command) {
        return ApiResponse.ok(sysDictItemCommandService.update(command, menuId, "/sys/dict/item/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictItemCommandService.delete(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictItemCommandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictItemCommandService.wipe(ids));
    }
}
