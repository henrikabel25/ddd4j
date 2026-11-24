package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;

import java.time.ZoneOffset;
import java.util.List;

/**
 * 规则集合版本戳：格式为 {@code count:sum(version):max(update_time)} 三元组。
 * 语义：参与比对的规则行集合发生任何增（count 变）、删（count 变）、改（version/update_time 变）都会改变戳值，
 * 用于 saveByMenu 乐观锁比对——入参戳与当前库内戳不一致即视为并发冲突。
 * <p>坐标随 D1/D15/D18 收敛后，"集合"的口径是<b>同一 (数据类, 动作, 主体组)</b> 下的规则行
 * （{@link RuleSubjectFingerprint#groupRows}）：{@code ruleConsole} 逐主体组各给一份戳，
 * {@code saveByMenu} 只锁、只替换自己那一组，同 (数据类, 动作) 的别的主体组改动互不干扰。
 */
public final class RuleVersionStamp {

    private RuleVersionStamp() {
    }

    public static String of(List<PermissionColumnRuleEntity> rows) {
        long count = rows.size();
        long versionSum = 0;
        long maxUpdateTime = 0;
        for (PermissionColumnRuleEntity row : rows) {
            versionSum += row.getVersion() == null ? 0 : row.getVersion();
            if (row.getUpdateTime() != null) {
                maxUpdateTime = Math.max(maxUpdateTime, row.getUpdateTime().toEpochSecond(ZoneOffset.UTC));
            }
        }
        return count + ":" + versionSum + ":" + maxUpdateTime;
    }
}
