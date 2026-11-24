package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;

import java.time.ZoneOffset;
import java.util.List;

/**
 * 规则集合版本戳：格式为 {@code count:sum(version):sum(id):max(update_time)} 四元组。
 * 语义：参与比对的规则行集合发生任何增（count 变）、删（count 变）、改（version/update_time 变）都会改变戳值，
 * 用于 saveByMenu 乐观锁比对——入参戳与当前库内戳不一致即视为并发冲突。
 * <p>坐标随 D1/D15/D18 收敛后，"集合"的口径是<b>同一 (数据类, 动作, 主体组)</b> 下的规则行
 * （{@link RuleSubjectFingerprint#groupRows}）：{@code ruleConsole} 逐主体组各给一份戳，
 * {@code saveByMenu} 只锁、只替换自己那一组，同 (数据类, 动作) 的别的主体组改动互不干扰。
 * <p><b>为什么要加 {@code sum(id)} 这一项</b>（序号 5 真机验收时发现）：{@code saveByMenu} 是整组替换，
 * 提交里不带 id 的那条规则走的是"物理撤销旧行 + 插入新行"，新行 {@code version} 从 0 起算；
 * 若替换前后行数相同、又落在同一秒内（{@code update_time} 只有秒精度），
 * 三项 {@code count:sum(version):max(update_time)} 一模一样，后一次提交会漏判成"没人动过"。
 * 雪花 id 每插一行都是新的，把它计入戳值即可让"换了行"这件事无论时钟多粗都留痕。
 */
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
