package com.ddd4j.application.service.permissionColumn;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * 列级权限写路径守卫（各业务 CommandService 的统一接入点，D8）：
 * update：旧实体已 load、新命令 apply 之前，命令中白名单外字段用旧领域对象值回填（V4，防回显剔除后提交清空）；
 * create：组装值对象之前，命令中白名单外字段置 null 忽略提交值（V5；create 按钮无规则时 resolver 内部兄弟兜底，V6）。
 * all=true / menuId 为 null / 解析异常一律 fail-open 不动命令。
 */
@Component
@RequiredArgsConstructor
public class ColumnScopeWriteGuard {

    private final ColumnScopeResolver columnScopeResolver;

    /**
     * update 接入点：解析当前用户在 (pageMenuId, apiPath) 下的可见字段，白名单外字段用 oldDomain 同名字段值回填命令。
     */
    public Mono<Void> backfillForUpdate(Long menuId, String apiPath, Object command, Object oldDomain) {
        if (menuId == null || command == null || oldDomain == null) {
            return Mono.empty();
        }
        return columnScopeResolver.resolve(menuId, apiPath)
                .doOnNext(result -> {
                    if (!result.isAll()) {
                        ColumnFieldIntrospector.backfill(command, oldDomain, result.getVisibleFields());
                    }
                })
                .then();
    }

    /**
     * create 接入点：解析当前用户在 (pageMenuId, apiPath) 下的可见字段，白名单外字段置 null 忽略提交值。
     */
    public Mono<Void> stripForCreate(Long menuId, String apiPath, Object command) {
        if (menuId == null || command == null) {
            return Mono.empty();
        }
        return columnScopeResolver.resolve(menuId, apiPath)
                .doOnNext(result -> {
                    if (!result.isAll()) {
                        ColumnFieldIntrospector.strip(command, result.getVisibleFields());
                    }
                })
                .then();
    }
}
