package com.ddd4j.web;

import com.ddd4j.application.service.gen.GenProjectInfoCommandService;
import com.ddd4j.application.service.gen.GenProjectInfoQueryService;
import com.ddd4j.application.service.gen.dto.GenProjectInfoCommand;
import com.ddd4j.application.service.gen.dto.GenProjectInfoQuery;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/gen/projectInfo")
@RequiredArgsConstructor
public class GenProjectInfoController {

    private final GenProjectInfoQueryService genProjectInfoQueryService;

    private final GenProjectInfoCommandService genProjectInfoCommandService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody @Validated Mono<GenProjectInfoQuery> query) {
        return ApiResponse.validated(query, q -> genProjectInfoQueryService.index(menuId, q));
    }

    @PostMapping("/queryInfoByTableName")
    public Mono<ApiResponse> getInfo(@RequestParam("tableName") String tableName) {
        return ApiResponse.ok(genProjectInfoQueryService.queryGenInfoByTableName(tableName));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenProjectInfoCommand command) {
        return ApiResponse.ok(genProjectInfoCommandService.create(command, menuId, "/gen/projectInfo/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenProjectInfoCommand command) {
        return ApiResponse.ok(genProjectInfoCommandService.update(command, menuId, "/gen/projectInfo/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestBody GenProjectInfoCommand command) {
        return ApiResponse.ok(genProjectInfoCommandService.delete(command));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(genProjectInfoCommandService.wipeByIds(ids));
    }
}
