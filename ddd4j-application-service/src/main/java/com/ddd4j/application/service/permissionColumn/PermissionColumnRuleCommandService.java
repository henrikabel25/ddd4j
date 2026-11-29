package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import com.ddd4j.domain.permissionColumn.ColumnRuleAction;
import com.ddd4j.domain.permissionColumn.ColumnRuleCoordinate;
import com.ddd4j.domain.permissionColumn.DeletePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainFactory;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionColumn.RestorePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNotFoundException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRequiredFieldMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRuleDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnVersionConflictException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionColumnRuleCommandService {

    private final PermissionColumnRuleDomainRepository permissionColumnRuleDomainRepository;

    private final PermissionColumnRuleDomainFactory permissionColumnRuleDomainFactory;

    private final DeletePermissionColumnRuleDomainService deletePermissionColumnRuleDomainService;

    private final RestorePermissionColumnRuleDomainService restorePermissionColumnRuleDomainService;

    private final WipePermissionColumnRuleDomainService wipePermissionColumnRuleDomainService;

    private final PermissionColumnRuleRepository permissionColumnRuleRepository;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final ScanBaseline scanBaseline;

    private final RuleSubjectFingerprint fingerprint;

    private final OwnerRoleChecker ownerRoleChecker;

    private final ColumnInventoryScanner columnInventoryScanner;

    private final ColumnConsoleScopeGuard consoleScopeGuard;

    private final ObjectMapper objectMapper;

    private final MessageSource messageSource;

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    public Mono<String> refreshBaseline(Locale locale) {
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> {
                    if (!Boolean.TRUE.equals(isOwner)) {
                        return Mono.error(new AccessDeniedException("Only owner roles can refresh the column inventory"));
                    }
                    return columnInventoryScanner.refreshExclusive()
                            .map(result -> messageSource.getMessage(
                                    "message.permissionColumn.refreshBaseline.success",
                                    new Object[]{result.viewCount(), result.commandCount()}, locale));
                });
    }

    public Mono<Long> create(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            return consoleScopeGuard.isOwner().flatMap(owner -> {
                Mono<PermissionColumnRuleBasicInfo> effective = owner
                        ? Mono.just(basicInfo)
                        : consoleScopeGuard.requireClassAccess(basicInfo.targetClass())
                                .then(consoleScopeGuard.visibleFields(basicInfo.targetClass()))
                                .map(visible -> boundFields(basicInfo, null, visible));
                return effective.flatMap(info -> permissionColumnRuleRepository
                        .findByTargetClassAndDeleteStatus(info.targetClass(), false)
                        .collectList()
                        .map(rows -> {
                            requireSubjectKeyFree(takenKeys(rows, info.action(), Set.of()), List.of(info));
                            return info;
                        }));
            }).flatMap(this::newDomain)
                    .flatMap(domain -> permissionColumnRuleDomainRepository.save(domain))
                    .flatMap(id -> invalidateGrantCaches().thenReturn(id));
        });
    }

    public Mono<Void> update(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            return permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(command.getId()))
                    .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                    .flatMap(domain -> consoleScopeGuard.isOwner().flatMap(owner -> {
                        Mono<PermissionColumnRuleBasicInfo> effective = owner
                                ? Mono.just(basicInfo)
                                : consoleScopeGuard.requireClassAccess(basicInfo.targetClass())
                                        .then(consoleScopeGuard.visibleFields(basicInfo.targetClass()))
                                        .map(visible -> boundFields(basicInfo,
                                                domain.getPermissionColumnRuleBasicInfo(), visible));
                        return effective.flatMap(info -> permissionColumnRuleRepository
                                .findByTargetClassAndDeleteStatus(info.targetClass(), false)
                                .collectList()
                                .doOnNext(rows -> requireSubjectKeyFree(takenKeys(rows, info.action(),
                                        Set.of(domain.getPermissionColumnRuleId().value())), List.of(info)))
                                .thenReturn(info))
                                .flatMap(info -> {
                                    domain.update(info);
                                    return permissionColumnRuleDomainRepository.save(domain);
                                });
                    }));
        }).then(invalidateGrantCaches());
    }

    /**
     * D21③ on a single rule: submitted hidden fields must already be stored on it (no new hidden
     * fields), and stored hidden fields the operator cannot see are filled back, never dropped.
     */
    private PermissionColumnRuleBasicInfo boundFields(PermissionColumnRuleBasicInfo desired,
                                                      PermissionColumnRuleBasicInfo stored,
                                                      Set<String> visible) {
        Set<String> hidden = hiddenFields(desired.targetClass(), visible);
        if (hidden.isEmpty()) {
            return desired;
        }
        List<String> submittedHidden = desired.excludedFieldNames().stream().filter(hidden::contains).toList();
        List<String> storedHidden = stored == null ? List.of()
                : stored.excludedFieldNames().stream().filter(hidden::contains).toList();
        if (!storedHidden.containsAll(submittedHidden)) {
            throw new MenuPermissionDeniedException();
        }
        LinkedHashSet<String> merged = new LinkedHashSet<>(desired.excludedFieldNames());
        merged.addAll(storedHidden);
        return new PermissionColumnRuleBasicInfo(desired.coordinate(), desired.roleIds(), desired.deptIds(),
                desired.deptTreeIds(), desired.postIds(), desired.userIds(),
                desired.coordinate().excludedFields(new ArrayList<>(merged)));
    }

    private Set<String> hiddenFields(String targetClass, Set<String> visible) {
        Set<String> hidden = new LinkedHashSet<>(scanBaseline.scanned(targetClass)
                .map(ScannedClass::fieldNamesAsSet).orElse(Set.of()));
        hidden.removeAll(visible == null ? Set.of() : visible);
        return hidden;
    }

    private Mono<PermissionColumnRuleDomain> newDomain(PermissionColumnRuleBasicInfo basicInfo) {
        PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
        domain.create();
        return Mono.just(domain);
    }

    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> saveByMenu(Long menuId, SaveMenuRulesCommand command) {
        return consoleScopeGuard.isOwner().flatMap(owner -> {
            Mono<Void> access = owner ? Mono.empty()
                    : consoleScopeGuard.requireClassAccess(command.getTargetClass());
            Mono<Set<String>> visible = owner ? Mono.just(Set.of())
                    : consoleScopeGuard.visibleFields(command.getTargetClass());
            return access.then(visible)
                    .flatMap(visibleFields -> doSaveByMenu(menuId, command, owner, visibleFields));
        }).then(invalidateGrantCaches());
    }

    private Mono<Void> doSaveByMenu(Long menuId, SaveMenuRulesCommand command, boolean owner, Set<String> visible) {
        ColumnRuleCoordinate coordinate = ColumnRuleCoordinate.of(command.getTargetClass(), command.getAction());
        List<SaveMenuRulesCommand.RuleItem> rules = command.getRules() == null ? List.of() : command.getRules();

        Set<Long> seenIds = new HashSet<>();
        for (SaveMenuRulesCommand.RuleItem rule : rules) {
            if (rule.getId() != null && !seenIds.add(rule.getId())) {
                return Mono.error(new PermissionColumnRuleDuplicateException());
            }
        }

        List<PermissionColumnRuleBasicInfo> desiredList = new ArrayList<>();
        for (SaveMenuRulesCommand.RuleItem rule : rules) {
            desiredList.add(toBasicInfo(coordinate, rule));
        }
        validateAgainstBaseline(coordinate, desiredList);

        Map<Long, PermissionColumnRuleBasicInfo> desiredById = new HashMap<>();
        List<PermissionColumnRuleBasicInfo> desiredNew = new ArrayList<>();
        for (int i = 0; i < rules.size(); i++) {
            PermissionColumnRuleBasicInfo basicInfo = desiredList.get(i);
            Long id = rules.get(i).getId();
            if (id == null) {
                desiredNew.add(basicInfo);
            } else {
                desiredById.put(id, basicInfo);
            }
        }

        return permissionColumnRuleRepository
                .lockIdsByTargetClassAndAction(coordinate.targetClass(), coordinate.action().name()).collectList()
                .then(permissionColumnRuleRepository
                        .findByTargetClassAndDeleteStatus(coordinate.targetClass(), false).collectList())
                .flatMap(rowsOf -> {
                    List<PermissionColumnRuleEntity> groupRows = fingerprint.groupRows(rowsOf,
                            coordinate.action(), command.getSubjectKey());
                    if (!RuleVersionStamp.of(groupRows).equals(command.getVersion())) {
                        return Mono.<Void>error(new PermissionColumnVersionConflictException());
                    }
                    Set<Long> groupIds = new HashSet<>();
                    groupRows.forEach(row -> groupIds.add(row.getId()));
                    Set<String> taken = takenKeys(rowsOf, coordinate.action(), groupIds);
                    requireSubjectKeyFree(taken, desiredList);
                    if (!owner) {
                        applyGroupFieldUpperBound(coordinate.targetClass(), visible, desiredById, desiredNew, groupRows);
                    }
                    return Flux.fromIterable(groupRows)
                            .map(PermissionColumnRuleEntity::getId)
                            .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id))
                                    .switchIfEmpty(Mono.empty()))
                            .collectList()
                            .flatMap(existing -> replaceGroup(desiredById, desiredNew, existing));
                });
    }

    /**
     * D21③ for a group save: no new hidden field may be introduced, omitted hidden fields are
     * backfilled, and a rule that carries hidden fields cannot be dropped wholesale.
     */
    private void applyGroupFieldUpperBound(String targetClass, Set<String> visible,
                                           Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                           List<PermissionColumnRuleBasicInfo> desiredNew,
                                           List<PermissionColumnRuleEntity> groupRows) {
        Set<String> hidden = hiddenFields(targetClass, visible);
        if (hidden.isEmpty()) {
            return;
        }
        for (PermissionColumnRuleBasicInfo info : desiredNew) {
            if (info.excludedFieldNames().stream().anyMatch(hidden::contains)) {
                throw new MenuPermissionDeniedException();
            }
        }
        Map<Long, PermissionColumnRuleEntity> storedById = new HashMap<>();
        groupRows.forEach(row -> storedById.put(row.getId(), row));
        for (Map.Entry<Long, PermissionColumnRuleBasicInfo> entry : desiredById.entrySet()) {
            PermissionColumnRuleEntity storedRow = storedById.get(entry.getKey());
            List<String> storedHidden = storedRow == null ? List.of()
                    : readExcluded(storedRow.getExcludedFields()).stream().filter(hidden::contains).toList();
            PermissionColumnRuleBasicInfo desired = entry.getValue();
            List<String> submittedHidden = desired.excludedFieldNames().stream().filter(hidden::contains).toList();
            if (!storedHidden.containsAll(submittedHidden)) {
                throw new MenuPermissionDeniedException();
            }
            LinkedHashSet<String> merged = new LinkedHashSet<>(desired.excludedFieldNames());
            merged.addAll(storedHidden);
            if (merged.size() != desired.excludedFieldNames().size()) {
                entry.setValue(new PermissionColumnRuleBasicInfo(desired.coordinate(), desired.roleIds(),
                        desired.deptIds(), desired.deptTreeIds(), desired.postIds(), desired.userIds(),
                        desired.coordinate().excludedFields(new ArrayList<>(merged))));
            }
        }
        for (PermissionColumnRuleEntity row : groupRows) {
            if (desiredById.containsKey(row.getId())) {
                continue;
            }
            if (readExcluded(row.getExcludedFields()).stream().anyMatch(hidden::contains)) {
                throw new MenuPermissionDeniedException();
            }
        }
    }

    private List<String> readExcluded(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to read permission column excluded fields", ex);
        }
    }

    public Mono<Void> cascadeRemoveRoleIds(List<Long> roleIds) {
        return cascadeRemoveSubjects(roleIds, SubjectDimension.ROLE);
    }

    public Mono<Void> cascadeRemoveDeptIds(List<Long> deptIds) {
        return cascadeRemoveSubjects(deptIds, SubjectDimension.DEPT);
    }

    public Mono<Void> cascadeRemovePostIds(List<Long> postIds) {
        return cascadeRemoveSubjects(postIds, SubjectDimension.POST);
    }

    public Mono<Void> cascadeRemoveUserIds(List<Long> userIds) {
        return cascadeRemoveSubjects(userIds, SubjectDimension.USER);
    }

    public Mono<Void> cascadeWipeByMenuIds(List<Long> menuIds) {
        if (CollectionUtils.isEmpty(menuIds)) {
            return Mono.empty();
        }
        return permissionColumnRuleRepository.findByMenuIdIn(menuIds)
                .filter(fingerprint::hasCoordinate)
                .map(PermissionColumnRuleEntity::getId)
                .collectList()
                .flatMap(ids -> ids.isEmpty() ? Mono.empty() : wipePermissionColumnRuleDomainService.wipeByIds(ids))
                .then(invalidateGrantCaches());
    }

    /**
     * Subject dimension: which column a cascade cleanup has to clear.
     */
    private enum SubjectDimension {
        ROLE, DEPT, POST, USER
    }

    private Mono<Void> cascadeRemoveSubjects(List<Long> subjectIds, SubjectDimension dimension) {
        if (CollectionUtils.isEmpty(subjectIds)) {
            return Mono.empty();
        }
        Set<Long> removedIds = new HashSet<>(subjectIds);
        return permissionColumnRuleRepository.findAll()
                .filter(fingerprint::hasCoordinate)
                .map(PermissionColumnRuleEntity::getId)
                .collectList()
                .flatMapMany(Flux::fromIterable)
                .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id))
                        .switchIfEmpty(Mono.empty()))
                .collectList()
                .flatMap(domains -> {
                    List<Mono<?>> ops = new ArrayList<>();
                    List<Long> wipeIds = new ArrayList<>();
                    for (PermissionColumnRuleDomain domain : domains) {
                        PermissionColumnRuleBasicInfo info = domain.getPermissionColumnRuleBasicInfo();
                        List<Long> roleIds = new ArrayList<>(info.roleIds());
                        List<Long> deptIds = new ArrayList<>(info.deptIds());
                        List<Long> deptTreeIds = new ArrayList<>(info.deptTreeIds());
                        List<Long> postIds = new ArrayList<>(info.postIds());
                        List<Long> userIds = new ArrayList<>(info.userIds());
                        List<List<Long>> targets = switch (dimension) {
                            case ROLE -> List.of(roleIds);
                            case DEPT -> List.of(deptIds, deptTreeIds);
                            case POST -> List.of(postIds);
                            case USER -> List.of(userIds);
                        };
                        if (targets.stream().allMatch(list -> list.stream().noneMatch(removedIds::contains))) {
                            continue;
                        }
                        targets.forEach(list -> list.removeIf(removedIds::contains));
                        if (roleIds.isEmpty() && deptIds.isEmpty() && deptTreeIds.isEmpty()
                                && postIds.isEmpty() && userIds.isEmpty()) {
                            // aggregate invariant: a rule without subjects must not survive
                            wipeIds.add(domain.getPermissionColumnRuleId().value());
                        } else {
                            domain.update(new PermissionColumnRuleBasicInfo(info.coordinate(),
                                    roleIds, deptIds, deptTreeIds, postIds, userIds, info.excludedFields()));
                            ops.add(permissionColumnRuleDomainRepository.save(domain));
                        }
                    }
                    if (!wipeIds.isEmpty()) {
                        ops.add(wipePermissionColumnRuleDomainService.wipeByIds(wipeIds));
                    }
                    return Flux.concat(ops).then();
                })
                .then(invalidateGrantCaches());
    }

    private Mono<Void> invalidateGrantCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("user:*:menuWithoutPermissions").onErrorResume(e -> Mono.empty()))
                .then(reactiveRedisCacheHelper.deleteCache("auth:user:detail:*").onErrorResume(e -> Mono.empty()));
    }

    private PermissionColumnRuleBasicInfo toBasicInfo(String targetClass, String action, List<Long> roleIds,
                                                      List<Long> deptIds, List<Long> deptTreeIds, List<Long> postIds,
                                                      List<Long> userIds, List<String> excludedFields) {
        return PermissionColumnRuleBasicInfo.of(targetClass, action, roleIds, deptIds, deptTreeIds, postIds,
                userIds, excludedFields);
    }

    private PermissionColumnRuleBasicInfo toBasicInfo(ColumnRuleCoordinate coordinate,
                                                      SaveMenuRulesCommand.RuleItem rule) {
        return new PermissionColumnRuleBasicInfo(coordinate, rule.getRoleIds(), rule.getDeptIds(),
                rule.getDeptTreeIds(), rule.getPostIds(), rule.getUserIds(),
                coordinate.excludedFields(rule.getExcludedFields()));
    }

    private void validateAgainstBaseline(ColumnRuleCoordinate coordinate,
                                        List<PermissionColumnRuleBasicInfo> desiredList) {
        coordinate.requireKnownIn(scanBaseline.knownClassNames());
        ScannedClass scanned = scanBaseline.scanned(coordinate.targetClass())
                .orElseThrow(() -> new PermissionColumnTargetClassInvalidException(coordinate.targetClass()));
        Set<String> neverExcludable = new LinkedHashSet<>(scanned.structFields());
        neverExcludable.addAll(scanned.requiredFields());
        for (PermissionColumnRuleBasicInfo basicInfo : desiredList) {
            basicInfo.excludedFields().requireBelongTo(scanned.fieldNamesAsSet());
            Set<String> offended = new LinkedHashSet<>(basicInfo.excludedFieldNames());
            offended.retainAll(neverExcludable);
            if (!offended.isEmpty()) {
                throw new PermissionColumnRequiredFieldMissingException(coordinate.targetClass(), offended);
            }
        }
    }

    private Set<String> takenKeys(List<PermissionColumnRuleEntity> rows, ColumnRuleAction action, Set<Long> exceptIds) {
        Set<String> taken = new LinkedHashSet<>();
        for (PermissionColumnRuleEntity row : rows) {
            if (exceptIds.contains(row.getId()) || !action.name().equals(trimmed(row.getAction()))) {
                continue;
            }
            taken.add(fingerprint.of(row));
        }
        return taken;
    }

    private void requireSubjectKeyFree(Set<String> taken, List<PermissionColumnRuleBasicInfo> desiredList) {
        Set<String> keys = new HashSet<>(taken);
        for (PermissionColumnRuleBasicInfo basicInfo : desiredList) {
            if (!keys.add(basicInfo.subjectKey())) {
                throw new PermissionColumnRuleDuplicateException();
            }
        }
    }

    private static String trimmed(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private Mono<Void> replaceGroup(Map<Long, PermissionColumnRuleBasicInfo> desiredById,
                                    List<PermissionColumnRuleBasicInfo> desiredNew,
                                    List<PermissionColumnRuleDomain> existing) {
        Map<Long, PermissionColumnRuleDomain> existingById = new HashMap<>();
        for (PermissionColumnRuleDomain domain : existing) {
            existingById.put(domain.getPermissionColumnRuleId().value(), domain);
        }
        List<Mono<?>> ops = new ArrayList<>();

        for (PermissionColumnRuleBasicInfo basicInfo : desiredNew) {
            PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
            domain.create();
            ops.add(permissionColumnRuleDomainRepository.save(domain));
        }

        for (Map.Entry<Long, PermissionColumnRuleBasicInfo> entry : desiredById.entrySet()) {
            PermissionColumnRuleDomain current = existingById.get(entry.getKey());
            if (current == null) {
                return Mono.error(new PermissionColumnNotFoundException());
            }
            if (!entry.getValue().equals(current.getPermissionColumnRuleBasicInfo())) {
                current.update(entry.getValue());
                ops.add(permissionColumnRuleDomainRepository.save(current));
            }
        }

        List<Long> revokedIds = existing.stream()
                .map(domain -> domain.getPermissionColumnRuleId().value())
                .filter(id -> !desiredById.containsKey(id))
                .toList();
        if (!revokedIds.isEmpty()) {
            ops.add(wipePermissionColumnRuleDomainService.wipeByIds(revokedIds));
        }
        return Flux.concat(ops).then();
    }

    public Mono<Void> delete(List<Long> ids) {
        return deletePermissionColumnRuleDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restorePermissionColumnRuleDomainService.restoreByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipePermissionColumnRuleDomainService.wipeByIds(ids);
    }
}
