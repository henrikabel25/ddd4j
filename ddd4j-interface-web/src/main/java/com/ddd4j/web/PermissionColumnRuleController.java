package com.ddd4j.web;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.application.service.permissionColumn.PermissionColumnPreviewService;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleQueryService;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnPreviewQuery;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRulePageQuery;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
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

    /**
     * 规则控制台（契约 C-5）：入参 = 数据类全限定名（坐标第一段），一次返回该数据类的字段面
     * （候选/结构/必填/置灰）+ 三个动作各一份卡片（主体组规则 + 组内版本戳）。
     * <p><b>本需求不新增任何端点</b>：本项目的鉴权是 {@code AuthorizationManagerConfig} 按
     * {@code sys_menu.api = 请求路径} 反查权限码，未在菜单登记的路径一律 403；
     * 而契约 C-5 明确"不新增 sys_menu 按钮与权限码"（复用 {@code sys:columnPermission:*} 三条既有登记：
     * ruleConsole / saveByMenu / preview）。页面 id 与实体组两个入参随坐标迁移（C-1）一并消失。
     */
    @PostMapping("/ruleConsole")
    public Mono<ApiResponse> ruleConsole(@RequestParam("targetClass") String targetClass) {
        return ApiResponse.ok(queryService.ruleConsole(targetClass));
    }

    @PostMapping("/preview")
    public Mono<ApiResponse> preview(@RequestBody @Valid PermissionColumnPreviewQuery query) {
        return ApiResponse.ok(previewService.preview(query));
    }

    @PostMapping("/saveByMenu")
    public Mono<ApiResponse> saveByMenu(@RequestBody @Valid SaveMenuRulesCommand command) {
        return ApiResponse.ok(commandService.saveByMenu(command));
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
}
