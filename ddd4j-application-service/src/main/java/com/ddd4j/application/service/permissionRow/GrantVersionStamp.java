package com.ddd4j.application.service.permissionRow;

import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionScopeDomain;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;

import java.time.ZoneOffset;
import java.util.List;

/**
 * Grant-set stamp: {@code count:sum(version):max(update_time)} — any insert, delete or
 * edit of the role grants moves it, which is exactly what saveByRole compares.
 */
public final class GrantVersionStamp {

    private GrantVersionStamp() {
    }

    public static String of(List<PermissionRowEntity> rows) {
        return of(rows, List.of());
    }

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

    public static String ofDomains(List<PermissionRowDomain> rows, List<PermissionScopeDomain> scopes) {
        long count = (rows == null ? 0 : rows.size()) + (scopes == null ? 0 : scopes.size());
        long versionSum = 0;
        long maxUpdateTime = 0;
        if (rows != null) {
            for (PermissionRowDomain row : rows) {
                versionSum += row.getVersion() == null ? 0 : row.getVersion();
                if (row.getUpdateTime() != null) {
                    maxUpdateTime = Math.max(maxUpdateTime, row.getUpdateTime().toEpochSecond(ZoneOffset.UTC));
                }
            }
        }
        if (scopes != null) {
            for (PermissionScopeDomain scope : scopes) {
                versionSum += scope.getVersion() == null ? 0 : scope.getVersion();
                if (scope.getUpdateTime() != null) {
                    maxUpdateTime = Math.max(maxUpdateTime, scope.getUpdateTime().toEpochSecond(ZoneOffset.UTC));
                }
            }
        }
        return count + ":" + versionSum + ":" + maxUpdateTime;
    }
}
