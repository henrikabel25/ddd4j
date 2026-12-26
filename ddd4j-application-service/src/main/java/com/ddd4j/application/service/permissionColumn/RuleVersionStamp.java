package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;

import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

public final class RuleVersionStamp {

    private RuleVersionStamp() {
    }

    public static String of(List<PermissionColumnRuleEntity> rows) {
        long count = rows.size();
        long versionSum = 0;
        long idSum = 0;
        long maxUpdateTime = 0;
        for (PermissionColumnRuleEntity row : rows) {
            versionSum += row.getVersion() == null ? 0 : row.getVersion();
            idSum += row.getId() == null ? 0 : row.getId();
            if (row.getUpdateTime() != null) {
                maxUpdateTime = Math.max(maxUpdateTime, row.getUpdateTime().toEpochSecond(ZoneOffset.UTC));
            }
        }
        return count + ":" + versionSum + ":" + idSum + ":" + maxUpdateTime;
    }

    public static String ofDomains(List<PermissionColumnRuleDomain> rows) {
        long count = rows == null ? 0 : rows.size();
        long versionSum = 0;
        long idSum = 0;
        long maxUpdateTime = 0;
        if (rows != null) {
            for (PermissionColumnRuleDomain row : rows) {
                versionSum += row.getVersion() == null ? 0 : row.getVersion();
                long id = row.getPermissionColumnRuleId() == null || row.getPermissionColumnRuleId().value() == null
                        ? 0 : row.getPermissionColumnRuleId().value();
                idSum += id;
                if (row.getUpdateTime() != null) {
                    maxUpdateTime = Math.max(maxUpdateTime, readRoundedSeconds(row.getUpdateTime()));
                }
            }
        }
        return count + ":" + versionSum + ":" + idSum + ":" + maxUpdateTime;
    }

    // Read-side permission_column.update_time is DATETIME(0); MySQL rounds fractional seconds half-up.
    private static long readRoundedSeconds(java.time.LocalDateTime time) {
        return time.plusNanos(500_000_000L).truncatedTo(ChronoUnit.SECONDS).toEpochSecond(ZoneOffset.UTC);
    }
}
