package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.PermissionColumnRuleCommand;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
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
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

    private final MenuScopeValidator menuScopeValidator;

    private final OwnerRoleChecker ownerRoleChecker;

    private final SysMenuRepository sysMenuRepository;

    private final ColumnInventoryScanner columnInventoryScanner;

    public Mono<String> refreshBaseline() {
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> {
                    if (!Boolean.TRUE.equals(isOwner)) {
                        return Mono.error(new AccessDeniedException("Only owner roles can refresh the column inventory"));
                    }
                    return columnInventoryScanner.refreshExclusive()
                            .map(result -> "数据清单已刷新：View " + result.viewCount()
                                    + " 个、Command " + result.commandCount() + " 个");
                });
    }

    public Mono<Long> create(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            return permissionColumnRuleRepository.findByTargetClassAndDeleteStatus(basicInfo.targetClass(), false)
                    .collectList()
                    .map(rows -> {
                        requireSubjectKeyFree(takenKeys(rows, basicInfo.action(), Set.of()), List.of(basicInfo));
                        return basicInfo;
                    });
        }).flatMap(this::newDomain)
                .flatMap(domain -> permissionColumnRuleDomainRepository.save(domain))
                .flatMap(id -> invalidateGrantCaches().thenReturn(id));
    }

    public Mono<Void> update(PermissionColumnRuleCommand command) {
        return Mono.defer(() -> {
            PermissionColumnRuleBasicInfo basicInfo = toBasicInfo(command.getTargetClass(), command.getAction(),
                    command.getRoleIds(), command.getDeptIds(), command.getDeptTreeIds(), command.getPostIds(),
                    command.getUserIds(), command.getExcludedFields());
            validateAgainstBaseline(basicInfo.coordinate(), List.of(basicInfo));
            return permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(command.getId()))
                    .switchIfEmpty(Mono.error(new PermissionColumnNotFoundException()))
                    .flatMap(domain -> permissionColumnRuleRepository
                            .findByTargetClassAndDeleteStatus(basicInfo.targetClass(), false)
                            .collectList()
                            .doOnNext(rows -> requireSubjectKeyFree(takenKeys(rows, basicInfo.action(),
                                    Set.of(domain.getPermissionColumnRuleId().value())), List.of(basicInfo)))
                            .thenReturn(domain))
                    .flatMap(domain -> {
                        domain.update(basicInfo);
                        return permissionColumnRuleDomainRepository.save(domain);
                    });
        }).then(invalidateGrantCaches());
    }

    private Mono<PermissionColumnRuleDomain> newDomain(PermissionColumnRuleBasicInfo basicInfo) {
        PermissionColumnRuleDomain domain = permissionColumnRuleDomainFactory.newInstance(basicInfo);
        domain.create();
        return Mono.just(domain);
    }

    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> saveByMenu(Long menuId, SaveMenuRulesCommand command) {
        return checkD21UpperBound(menuId, command.getTargetClass())
                .then(Mono.defer(() -> {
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
                        return Flux.fromIterable(groupRows)
                                .map(PermissionColumnRuleEntity::getId)
                                .flatMap(id -> permissionColumnRuleDomainRepository.load(new PermissionColumnRuleId(id))
                                        .switchIfEmpty(Mono.empty()))
                                .collectList()
                                .flatMap(existing -> replaceGroup(desiredById, desiredNew, existing));
                    });
        })).then(invalidateGrantCaches());
    }

    private Mono<Void> checkD21UpperBound(Long menuId, String targetClass) {
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .flatMap(isOwner -> {
                    if (Boolean.TRUE.equals(isOwner)) {
                        return Mono.empty();
                    }
                    return checkTargetClassAccess(targetClass);
                });
    }

    private Mono<Void> checkTargetClassAccess(String targetClass) {
        Set<String> pagePaths = scanBaseline.pagePathsOf(targetClass);
        if (pagePaths.isEmpty()) {
            return Mono.empty();
        }
        return Flux.fromIterable(pagePaths)
                .flatMap(pagePath -> sysMenuRepository.findByComponentAndMenuTypeAndDeleteStatus(pagePath, 2, false))
                .flatMap(menu -> menuScopeValidator.isAuthorizedForCurrentUser(menu.getId()))
                .filter(authorized -> authorized)
                .hasElements()
                .flatMap(hasAccess -> {
                    if (Boolean.TRUE.equals(hasAccess)) {
                        return Mono.<Void>empty();
                    }
                    return Mono.error(new MenuPermissionDeniedException());
                });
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
