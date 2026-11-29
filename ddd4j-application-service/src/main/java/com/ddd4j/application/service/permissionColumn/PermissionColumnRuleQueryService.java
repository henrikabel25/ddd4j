package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.dto.DataClassSummaryView;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRulePageQuery;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleView;
import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleViewMapStruct;
import com.ddd4j.application.service.permissionColumn.dto.RuleConsoleView;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.ColumnRuleCoordinate;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionColumnRuleQueryService {

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final PermissionColumnRuleViewMapStruct mapStruct;

    private final ObjectMapper objectMapper;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final ScanBaseline scanBaseline;

    private final RuleSubjectFingerprint fingerprint;

    private final OwnerRoleChecker ownerRoleChecker;

    private final ColumnConsoleScopeGuard consoleScopeGuard;

    @Autowired(required = false)
    private MessageSource messageSource;

    public Mono<RuleConsoleView> ruleConsole(String targetClass) {
        String className = ColumnRuleCoordinate.requireClassName(targetClass);
        return ownerFlag().flatMap(owner -> {
            if (owner) {
                return loadRuleRows(className).map(rows -> assemble(className, rows, true, null));
            }
            return consoleScopeGuard.requireClassAccess(className)
                    .then(consoleScopeGuard.visibleFields(className))
                    .flatMap(visible -> loadRuleRows(className)
                            .map(rows -> assemble(className, rows, false, visible)));
        });
    }

    private Mono<Boolean> ownerFlag() {
        return ReactiveSecurityUtils.getCurrentUserId()
                .onErrorResume(AccessDeniedException.class, e -> Mono.empty())
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .defaultIfEmpty(false);
    }

    public Mono<List<DataClassSummaryView>> listDataClasses() {
        List<DataClassSummaryView> all = allDataClasses();
        return ownerFlag().flatMap(owner -> owner
                ? Mono.just(all)
                : consoleScopeGuard.accessibleClasses().map(accessible -> all.stream()
                        .filter(view -> accessible.contains(view.getTargetClass()))
                        .toList()));
    }

    private List<DataClassSummaryView> allDataClasses() {
        List<DataClassSummaryView> result = new ArrayList<>();
        for (ScannedClass scanned : scanBaseline.current().sortedClasses()) {
            DataClassSummaryView view = new DataClassSummaryView();
            view.setTargetClass(scanned.className());
            view.setSimpleName(scanned.simpleName());
            view.setPagePaths(new ArrayList<>(scanned.pagePaths()));
            view.setKnown(true);
            result.add(view);
        }
        return result;
    }

    public Mono<PageResponse<PermissionColumnRuleView>> index(PermissionColumnRulePageQuery query) {
        return page(query, false);
    }

    public Mono<PageResponse<PermissionColumnRuleView>> recycle(PermissionColumnRulePageQuery query) {
        return page(query, true);
    }

    private RuleConsoleView assemble(String className, List<PermissionColumnRuleEntity> rows, boolean owner,
                                     Set<String> visible) {
        RuleConsoleView view = new RuleConsoleView();
        view.setTargetClass(className);
        view.setSimpleName(simpleName(className));
        view.setOwner(owner);

        Optional<ScannedClass> scanned = scanBaseline.scanned(className);
        view.setKnown(scanned.isPresent());
        view.setPagePaths(sorted(scanned.map(ScannedClass::pagePaths).orElse(Set.of())));
        List<String> structFields = sorted(scanned.map(ScannedClass::structFields).orElse(Set.of()));
        List<String> requiredFields = sorted(scanned.map(ScannedClass::requiredFields).orElse(Set.of()));
        if (visible != null) {
            structFields = structFields.stream().filter(visible::contains).toList();
            requiredFields = requiredFields.stream().filter(visible::contains).toList();
        }
        view.setStructFields(structFields);
        view.setRequiredFields(requiredFields);
        Set<String> locked = new LinkedHashSet<>(structFields);
        locked.addAll(requiredFields);
        view.setLockedFields(new ArrayList<>(locked));

        Set<String> baselineKeys = new LinkedHashSet<>(scanned.map(ScannedClass::fieldNames).orElse(List.of()));
        Set<String> candidateKeys = new LinkedHashSet<>(baselineKeys);
        rows.forEach(row -> candidateKeys.addAll(readExcluded(row.getExcludedFields())));
        if (visible != null) {
            candidateKeys.retainAll(visible);
            Set<String> visibleInBaseline = new LinkedHashSet<>(baselineKeys);
            visibleInBaseline.retainAll(visible);
            view.setHiddenFieldCount(baselineKeys.size() - visibleInBaseline.size());
        }
        List<RuleConsoleView.FieldCandidateView> candidates = new ArrayList<>();
        candidateKeys.forEach(key -> candidates.add(toCandidateView(key, key)));
        view.setCandidates(candidates);

        List<RuleConsoleView.ActionConsole> actions = new ArrayList<>();
        for (ColumnRuleAction action : ColumnRuleAction.values()) {
            actions.add(actionConsole(action, rows, visible));
        }
        view.setActions(actions);
        return view;
    }

    private RuleConsoleView.ActionConsole actionConsole(ColumnRuleAction action, List<PermissionColumnRuleEntity> rows,
                                                        Set<String> visible) {
        RuleConsoleView.ActionConsole console = new RuleConsoleView.ActionConsole();
        console.setAction(action.name());

        Map<String, List<PermissionColumnRuleEntity>> rowsBySubject = new LinkedHashMap<>();
        rows.stream()
                .filter(row -> action.name().equals(trimmed(row.getAction())))
                .sorted(Comparator.comparing(row -> row.getId() == null ? 0L : row.getId()))
                .forEach(row -> rowsBySubject
                        .computeIfAbsent(fingerprint.of(row), key -> new ArrayList<>())
                        .add(row));

        List<RuleConsoleView.RuleItem> items = new ArrayList<>();
        rowsBySubject.forEach((subjectKey, groupRows) -> {
            String version = RuleVersionStamp.of(groupRows);
            groupRows.forEach(row -> items.add(toRuleItem(row, subjectKey, version, visible)));
        });
        items.sort(Comparator.comparing(RuleConsoleView.RuleItem::getSubjectKey));
        console.setRules(items);
        return console;
    }

    private RuleConsoleView.RuleItem toRuleItem(PermissionColumnRuleEntity row, String subjectKey, String version,
                                                Set<String> visible) {
        RuleConsoleView.RuleItem item = new RuleConsoleView.RuleItem();
        item.setId(row.getId());
        item.setSubjectKey(subjectKey);
        item.setVersion(version);
        item.setRoleIds(readIds(row.getRoleIds()));
        item.setDeptIds(readIds(row.getDeptIds()));
        item.setDeptTreeIds(readIds(row.getDeptTreeIds()));
        item.setPostIds(readIds(row.getPostIds()));
        item.setUserIds(readIds(row.getUserIds()));
        List<String> excluded = readExcluded(row.getExcludedFields());
        if (visible != null) {
            excluded = excluded.stream().filter(visible::contains).toList();
        }
        item.setExcludedFields(excluded);
        return item;
    }

    private static String simpleName(String className) {
        int last = className.lastIndexOf('.');
        return last < 0 ? className : className.substring(last + 1);
    }

    private Mono<List<PermissionColumnRuleEntity>> loadRuleRows(String targetClass) {
        return permissionColumnRuleRepository.findByTargetClassAndDeleteStatus(targetClass, false).collectList();
    }

    private Mono<PageResponse<PermissionColumnRuleView>> page(PermissionColumnRulePageQuery query, boolean recycled) {
        Criteria criteria = Criteria.where("delete_status").is(recycled);
        if (query.getRoleIds() != null && !query.getRoleIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("role_ids").is(query.getRoleIds()));
        }
        if (query.getMenuId() != null) {
            criteria = criteria.and(Criteria.where("menu_id").is(query.getMenuId()));
        }
        if (isNotBlank(query.getTargetClass())) {
            criteria = criteria.and(Criteria.where("target_class").is(query.getTargetClass().trim()));
        }
        if (isNotBlank(query.getAction())) {
            criteria = criteria.and(Criteria.where("action").is(query.getAction().trim()));
        }
        if (query.getDeptIds() != null && !query.getDeptIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_ids").is(query.getDeptIds()));
        }
        if (query.getDeptTreeIds() != null && !query.getDeptTreeIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("dept_tree_ids").is(query.getDeptTreeIds()));
        }
        if (query.getPostIds() != null && !query.getPostIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("post_ids").is(query.getPostIds()));
        }
        if (query.getUserIds() != null && !query.getUserIds().isEmpty()) {
            criteria = criteria.and(Criteria.where("user_ids").is(query.getUserIds()));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<PermissionColumnRuleView>> list = r2dbcEntityTemplate.select(PermissionColumnRuleEntity.class)
                .matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), PermissionColumnRuleEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(),
                query.getPageSize()));
    }

    private static boolean isNotBlank(String raw) {
        return raw != null && !raw.isBlank();
    }

    private static String trimmed(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private static RuleConsoleView.FieldCandidateView toCandidateView(String key, String label) {
        RuleConsoleView.FieldCandidateView view = new RuleConsoleView.FieldCandidateView();
        view.setKey(key);
        view.setLabel(label);
        return view;
    }

    private List<String> sorted(Set<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        return keys.stream().sorted().toList();
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, LONG_LIST);
        } catch (JsonProcessingException ex) {
            log.warn(message("log.permissionColumn.rule.subjectJsonInvalid", json), ex);
            return List.of();
        }
    }

    private List<String> readExcluded(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException ex) {
            log.warn(message("log.permissionColumn.rule.excludedJsonInvalid", json), ex);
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
