package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

@Slf4j
@Component
@RequiredArgsConstructor
public class RuleSubjectFingerprint {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private MessageSource messageSource;

    public String of(PermissionColumnRuleEntity row) {
        return PermissionColumnRuleBasicInfo.subjectKeyOf(readIds(row.getRoleIds()), readIds(row.getDeptIds()),
                readIds(row.getDeptTreeIds()), readIds(row.getPostIds()), readIds(row.getUserIds()));
    }

    public String of(PermissionColumnRuleBasicInfo info) {
        return info == null ? "" : info.subjectKey();
    }

    public String of(PermissionColumnRuleDomain domain) {
        return domain == null ? "" : of(domain.getPermissionColumnRuleBasicInfo());
    }

    public List<PermissionColumnRuleDomain> groupDomains(List<PermissionColumnRuleDomain> rows,
                                                         ColumnRuleAction action, String subjectKey) {
        return rows.stream()
                .filter(row -> row.getPermissionColumnRuleBasicInfo() != null)
                .filter(row -> action.name().equals(row.getPermissionColumnRuleBasicInfo().action().name()))
                .filter(row -> subjectKey.equals(of(row)))
                .toList();
    }

    public List<PermissionColumnRuleEntity> groupRows(List<PermissionColumnRuleEntity> rows, ColumnRuleAction action,
                                                      String subjectKey) {
        return rows.stream()
                .filter(row -> action.name().equals(trim(row.getAction())))
                .filter(row -> subjectKey.equals(of(row)))
                .toList();
    }

    public ColumnRuleAction actionOf(PermissionColumnRuleEntity row) {
        try {
            return ColumnRuleAction.from(row.getAction());
        } catch (RuntimeException ex) {
            return null;
        }
    }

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
            log.warn(message("log.permissionColumn.rule.subjectJsonInvalidFingerprint", json), ex);
            return List.of();
        }
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
