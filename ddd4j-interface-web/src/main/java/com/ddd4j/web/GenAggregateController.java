package com.ddd4j.web;

import com.ddd4j.application.service.gen.GenAggregateCommandService;
import com.ddd4j.application.service.gen.GenAggregateQueryService;
import com.ddd4j.application.service.gen.dto.GenAggregateCommand;
import com.ddd4j.application.service.gen.dto.GenAggregatePageQuery;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/gen/aggregate")
public class GenAggregateController {

    private final GenAggregateCommandService commandService;

    private final GenAggregateQueryService queryService;

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                       @RequestBody @Validated Mono<GenAggregatePageQuery> query) {
        return ApiResponse.validated(query, q -> queryService.index(menuId, q));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenAggregateCommand command) {
        return ApiResponse.ok(commandService.create(command, menuId, "/gen/aggregate/create"));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
                                    @RequestBody GenAggregateCommand command) {
        return ApiResponse.ok(commandService.update(command, menuId, "/gen/aggregate/update"));
    }

    @DeleteMapping("/wipe")
    public Mono<ApiResponse> wipe(@RequestParam("ids") List<Long> ids) {
        return ApiResponse.ok(commandService.wipe(ids));
    }
}
