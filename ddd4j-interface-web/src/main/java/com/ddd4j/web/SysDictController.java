package com.ddd4j.web;

import com.ddd4j.application.service.dict.SysDictCommandService;
import com.ddd4j.application.service.dict.SysDictQueryService;
import com.ddd4j.application.service.dict.dto.SysDictCommand;
import com.ddd4j.application.service.dict.dto.SysDictPageQuery;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/sys/dict")
@RequiredArgsConstructor
public class SysDictController {

    private final SysDictCommandService sysDictCommandService;

    private final SysDictQueryService sysDictQueryService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody @Validated Mono<SysDictPageQuery> query) {
        return ApiResponse.validated(query, q -> sysDictQueryService.index(menuId, q));
    }

    @PostMapping("/queryAll")
    public Mono<ApiResponse> getAll() {
        return ApiResponse.ok(sysDictQueryService.queryAll());
    }

    @PostMapping("/queryItemByDictCode")
    public Mono<ApiResponse> getItemByDictCode(@RequestParam("dictCode") String dictCode) {
        return ApiResponse.ok(sysDictQueryService.queryDictByCode(dictCode));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                        @RequestBody @Validated Mono<SysDictPageQuery> query) {
        return ApiResponse.validated(query, q -> sysDictQueryService.recycle(menuId, q));
    }

    @PostMapping("/getItemLabel")
    public Mono<ApiResponse> getItemLabel(@RequestParam("dictCode") String dictCode, @RequestParam("itemValue") Integer itemValue) {
        return ApiResponse.ok(sysDictQueryService.queryItemLabelByDictCode(dictCode, itemValue));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysDictCommand command) {
        return ApiResponse.ok(sysDictCommandService.create(command, menuId, "/sys/dict/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody SysDictCommand command) {
        return ApiResponse.ok(sysDictCommandService.update(command, menuId, "/sys/dict/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictCommandService.delete(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictCommandService.wipe(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(sysDictCommandService.restore(ids));
    }
}
