package com.ddd4j.application.service.permissionRow;

import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;

import java.time.ZoneOffset;
import java.util.List;

/**
 * 授权集合版本戳：格式为 {@code count:sum(version):max(update_time)} 三元组。
 * 语义：该角色授权行发生任何增（count 变）、删（count 变）、改（version/update_time 变）都会改变戳值，
 * 用于 saveByRole 乐观锁比对——入参戳与当前库内戳不一致即视为并发冲突。
 */
public final class GrantVersionStamp {

    private GrantVersionStamp() {
    }

    public static String of(List<PermissionRowEntity> rows) {
        return of(rows, List.of());
    }

    /**
     * 两表合并戳：一次 {@code saveByRole} 同时全量替换"能不能进"（permission_row）与
     * "能看哪些行"（permission_scope），只比前者的话，改范围不碰授权行的保存就永远拿旧戳过关，
     * 并发覆盖无人发现。故 count / version 求和 / update_time 取大都跨两张表算。
     */
    public static String of(List<PermissionRowEntity> rows, List<PermissionScopeEntity> scopes) {
        long count = rows.size() + scopes.size();
        long versionSum = 0;
        long maxUpdateTime = 0;
        for (PermissionRowEntity row : rows) {
            versionSum += row.getVersion() == null ? 0 : row.getVersion();
            if (row.getUpdateTime() != null) {
                maxUpdateTime = Math.max(maxUpdateTime, row.getUpdateTime().toEpochSecond(ZoneOffset.UTC));
            }
        }
        for (PermissionScopeEntity scope : scopes) {
            versionSum += scope.getVersion() == null ? 0 : scope.getVersion();
            if (scope.getUpdateTime() != null) {
                maxUpdateTime = Math.max(maxUpdateTime, scope.getUpdateTime().toEpochSecond(ZoneOffset.UTC));
            }
        }
        return count + ":" + versionSum + ":" + maxUpdateTime;
    }
}
