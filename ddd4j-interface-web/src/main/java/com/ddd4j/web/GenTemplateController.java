package com.ddd4j.web;

import com.ddd4j.application.service.gen.GenTemplateCommandService;
import com.ddd4j.application.service.gen.GenTemplateQueryService;
import com.ddd4j.application.service.gen.dto.GenTemplateCommand;
import com.ddd4j.application.service.gen.dto.GenTemplatePageQuery;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/gen/template")
public class GenTemplateController {

    private final GenTemplateQueryService genTemplateQueryService;

    private final GenTemplateCommandService genTemplateCommandService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody @Validated Mono<GenTemplatePageQuery> query) {
        return ApiResponse.validated(query, q -> genTemplateQueryService.index(menuId, q));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                        @RequestBody @Validated Mono<GenTemplatePageQuery> query) {
        return ApiResponse.validated(query, q -> genTemplateQueryService.recycle(menuId, q));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenTemplateCommand command) {
        return ApiResponse.ok(genTemplateCommandService.create(command, menuId, "/gen/template/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenTemplateCommand command) {
        return ApiResponse.ok(genTemplateCommandService.update(command, menuId, "/gen/template/update"));
    }

    @PostMapping("/delete")
    public Mono<ApiResponse> delete(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(genTemplateCommandService.delete(ids));
    }

    @PostMapping("/restore")
    public Mono<ApiResponse> restore(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(genTemplateCommandService.restore(ids));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(genTemplateCommandService.wipe(ids));
    }
}
