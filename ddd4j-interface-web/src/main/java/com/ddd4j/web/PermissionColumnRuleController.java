package com.ddd4j.web;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.application.service.permissionColumn.PermissionColumnPreviewService;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleQueryService;
import com.ddd4j.application.service.permissionColumn.StaleRulesCommandService;
import com.ddd4j.application.service.permissionColumn.StaleRulesQueryService;
import com.ddd4j.application.service.permissionColumn.dto.DataClassSummaryView;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewQuery;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRulePageQuery;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.application.service.permissionColumn.dto.StaleRulesView;
import com.ddd4j.application.service.permissionMenu.MenuIdRequestFilter;
import com.ddd4j.domain.util.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/permissionColumn/permissionColumn")
public class PermissionColumnRuleController {

    private final PermissionColumnRuleQueryService queryService;

    private final PermissionColumnRuleCommandService commandService;

    private final PermissionColumnPreviewService previewService;

    private final StaleRulesQueryService staleRulesQueryService;

    private final StaleRulesCommandService staleRulesCommandService;

    @PostMapping("/ruleConsole")
    public Mono<ApiResponse> ruleConsole(@RequestParam("targetClass") String targetClass) {
        return ApiResponse.ok(queryService.ruleConsole(targetClass));
    }

    @GetMapping("/dataClasses")
    public Mono<ApiResponse> listDataClasses() {
        return ApiResponse.ok(queryService.listDataClasses());
    }

    @PostMapping("/preview")
    public Mono<ApiResponse> preview(@RequestBody @Valid PermissionColumnPreviewQuery query) {
        return ApiResponse.ok(previewService.preview(query));
    }

    @PostMapping("/saveByMenu")
    public Mono<ApiResponse> saveByMenu(
            @RequestAttribute(value = MenuIdRequestFilter.MENU_ID_ATTRIBUTE, required = false) Long menuId,
            @RequestBody @Valid SaveMenuRulesCommand command) {
        return ApiResponse.ok(commandService.saveByMenu(menuId, command));
    }

    @PostMapping("/index")
    public Mono<ApiResponse> index(@RequestBody @Valid PermissionColumnRulePageQuery query) {
        return ApiResponse.ok(queryService.index(query));
    }

    @PostMapping("/recycle")
    public Mono<ApiResponse> recycle(@RequestBody @Valid PermissionColumnRulePageQuery query) {
        return ApiResponse.ok(queryService.recycle(query));
    }

    @PostMapping("/create")
    public Mono<ApiResponse> create(@RequestBody @Valid PermissionColumnRuleCommand command) {
        return ApiResponse.ok(commandService.create(command));
    }

    @PutMapping("/update")
    public Mono<ApiResponse> update(@RequestBody @Valid PermissionColumnRuleCommand command) {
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

    @GetMapping("/staleRules")
    public Mono<ApiResponse> staleRules() {
        return ApiResponse.ok(staleRulesQueryService.queryStaleRules());
    }

    @PostMapping("/deleteStaleRules")
    public Mono<ApiResponse> deleteStaleRules(@RequestParam String targetClass) {
        return staleRulesCommandService.deleteStaleRules(targetClass)
                .then(Mono.just(ApiResponse.empty()));
    }

    @PostMapping("/migrateStaleRules")
    public Mono<ApiResponse> migrateStaleRules(
            @RequestParam String oldTargetClass,
            @RequestParam String newTargetClass) {
        return staleRulesCommandService.migrateStaleRules(oldTargetClass, newTargetClass)
                .then(Mono.just(ApiResponse.empty()));
    }

    @PostMapping("/refreshBaseline")
    public Mono<ApiResponse> refreshBaseline(java.util.Locale locale) {
        return ApiResponse.ok(commandService.refreshBaseline(locale));
    }
}
