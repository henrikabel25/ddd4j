package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 规则行的<b>主体组指纹</b>：把库里的五行 JSON 文本折算成坐标契约 C-1 第三段那个字符串，
 * 拼法只此一份（走 {@link PermissionColumnRuleBasicInfo#subjectKeyOf}），配置台与保存校验共用，
 * 免得读模型算出的键和写路径比对的键对不上——那会让"保存本组"永远报版本冲突。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RuleSubjectFingerprint {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;

    /**
     * 某条规则行的主体组指纹。
     * <p>JSON 读不回（老行写了非数组内容）时按"无主体"折算并 warn：这类行违反值对象不变量、
     * 运行期本就 fail-open 不生效，不能让它把整个级联清理或配置台带崩。
     */
    public String of(PermissionColumnRuleEntity row) {
        return PermissionColumnRuleBasicInfo.subjectKeyOf(readIds(row.getRoleIds()), readIds(row.getDeptIds()),
                readIds(row.getDeptTreeIds()), readIds(row.getPostIds()), readIds(row.getUserIds()));
    }

    /**
     * 从该数据类的全部规则行里挑出本次要替换的那一组：动作精确相等 + 指纹精确相等。
     * 它就是版本戳的口径面（D15），也是"整组替换"的作用范围 —— 同 (数据类, 动作) 的别的主体组不受牵连。
     */
    public List<PermissionColumnRuleEntity> groupRows(List<PermissionColumnRuleEntity> rows, ColumnRuleAction action,
                                                      String subjectKey) {
        return rows.stream()
                .filter(row -> action.name().equals(trim(row.getAction())))
                .filter(row -> subjectKey.equals(of(row)))
                .toList();
    }

    /**
     * 行的坐标第二段，读不出合法动作即为空（老行 {@code action} 默认值 {@code READ} 之外的脏值）。
     */
    public ColumnRuleAction actionOf(PermissionColumnRuleEntity row) {
        try {
            return ColumnRuleAction.from(row.getAction());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /**
     * 级联清理要跳过的行：没有数据类坐标的老行。它们构造不出值对象（1972），
     * 且在运行期永不生效，留着还是删掉对业务无影响（失效规则的删除/迁移入口另有专门一轮处理）。
     */
    public boolean hasCoordinate(PermissionColumnRuleEntity row) {
        return row.getTargetClass() != null && !row.getTargetClass().isBlank() && actionOf(row) != null;
    }

    private String trim(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<Long> ids = objectMapper.readValue(json, LONG_LIST);
            return ids == null ? List.of() : ids;
        } catch (JsonProcessingException | RuntimeException ex) {
            log.warn("列权限规则主体列不是合法 JSON 数组，按无主体折算：{}", json, ex);
            return List.of();
        }
    }
}
