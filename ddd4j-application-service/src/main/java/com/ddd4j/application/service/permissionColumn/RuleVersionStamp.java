package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;

import java.time.ZoneOffset;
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
}
