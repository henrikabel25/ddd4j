package com.springddd.application.service.permissionRow;

import com.springddd.infrastructure.persistence.entity.PermissionRowEntity;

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
        long count = rows.size();
        long versionSum = 0;
        long maxUpdateTime = 0;
        for (PermissionRowEntity row : rows) {
            versionSum += row.getVersion() == null ? 0 : row.getVersion();
            if (row.getUpdateTime() != null) {
                maxUpdateTime = Math.max(maxUpdateTime, row.getUpdateTime().toEpochSecond(ZoneOffset.UTC));
            }
        }
        return count + ":" + versionSum + ":" + maxUpdateTime;
    }
}
