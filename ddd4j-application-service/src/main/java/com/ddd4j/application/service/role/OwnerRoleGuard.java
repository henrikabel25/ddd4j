package com.ddd4j.application.service.role;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.role.RoleId;
import com.ddd4j.domain.role.SysRoleDomain;
import com.ddd4j.domain.role.SysRoleDomainRepository;
import com.ddd4j.domain.role.exception.LastOwnerProtectionException;
import com.ddd4j.domain.user.SysUserDomain;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.SysUserRoleDomain;
import com.ddd4j.domain.user.SysUserRoleDomainRepository;
import com.ddd4j.domain.user.UserRoleId;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

@Slf4j
@Component
@RequiredArgsConstructor
public class OwnerRoleGuard {

    private static final String TYPE_SYS_ROLE = "SYS_ROLE";
    private static final String TYPE_SYS_USER = "SYS_USER";
    private static final String TYPE_SYS_USER_ROLE = "SYS_USER_ROLE";

    private final SysRoleRepository sysRoleRepository;
    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysUserRepository sysUserRepository;

    @Autowired(required = false)
    private MessageSource messageSource;

    @Autowired(required = false)
    private SysRoleDomainRepository sysRoleDomainRepository;

    @Autowired(required = false)
    private SysUserRoleDomainRepository sysUserRoleDomainRepository;

    @Autowired(required = false)
    private SysUserDomainRepository sysUserDomainRepository;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    public Mono<Void> guard(List<Long> roleIdsBeingRemoved) {
        if (roleIdsBeingRemoved == null || roleIdsBeingRemoved.isEmpty()) {
            return Mono.empty();
        }
        Set<Long> removedRoleIds = normalizeIds(roleIdsBeingRemoved);
        if (removedRoleIds.isEmpty()) {
            return Mono.empty();
        }
        GuardPlan plan = new GuardPlan(removedRoleIds, Set.of(), Map.of(), Set.of());
        return Mono.deferContextual(context -> DataSourceRoute.isWrite(context)
                ? guardFromEvents(plan)
                : guardFromRead(roleIdsBeingRemoved));
    }

    public Mono<Void> guardUserInvalidation(Collection<Long> userIdsBeingInvalidated) {
        Set<Long> userIds = normalizeIds(userIdsBeingInvalidated);
        if (userIds.isEmpty()) {
            return Mono.empty();
        }
        GuardPlan plan = new GuardPlan(Set.of(), userIds, Map.of(), Set.of());
        return executeGuard(plan);
    }

    public Mono<Void> guardUserRoleReplacement(Long userId, Collection<Long> desiredRoleIds) {
        if (userId == null) {
            return Mono.empty();
        }
        Map<Long, Set<Long>> replacements = new LinkedHashMap<>();
        replacements.put(userId, normalizeIds(desiredRoleIds));
        GuardPlan plan = new GuardPlan(Set.of(), Set.of(), replacements, Set.of());
        return executeGuard(plan);
    }

    public Mono<Void> guardUserRoleRemoval(Collection<Long> linkIdsBeingRemoved) {
        Set<Long> linkIds = normalizeIds(linkIdsBeingRemoved);
        if (linkIds.isEmpty()) {
            return Mono.empty();
        }
        GuardPlan plan = new GuardPlan(Set.of(), Set.of(), Map.of(), linkIds);
        return executeGuard(plan);
    }

    private Mono<Void> executeGuard(GuardPlan plan) {
        if (plan.isEmpty()) {
            return Mono.empty();
        }
        return Mono.deferContextual(context -> DataSourceRoute.isWrite(context)
                ? guardFromEvents(plan)
                : guardFromRead(plan));
    }

    private Mono<Void> guardFromRead(List<Long> roleIdsBeingRemoved) {
        return sysRoleRepository.findAllById(roleIdsBeingRemoved)
                .filter(role -> Boolean.TRUE.equals(role.getOwnerStatus()) && Boolean.FALSE.equals(role.getDeleteStatus()))
                .map(SysRoleEntity::getId)
                .collectList()
                .flatMap(ownerRoleIdsBeingRemoved -> {
                    if (ownerRoleIdsBeingRemoved.isEmpty()) {
                        return Mono.empty();
                    }

                    return checkOwnerProtection(ownerRoleIdsBeingRemoved);
                });
    }

    private Mono<Void> checkOwnerProtection(List<Long> ownerRoleIdsBeingRemoved) {
        return sysRoleRepository.countByOwnerStatusTrueAndDeleteStatusFalse()
                .flatMap(totalOwnerRoles -> {
                    long remainingOwnerRoles = totalOwnerRoles - ownerRoleIdsBeingRemoved.size();

                    if (remainingOwnerRoles == 0) {
                        log.warn(message("log.role.lastOwner.all", totalOwnerRoles));
                        return Mono.error(new LastOwnerProtectionException());
                    }

                    return sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()
                            .map(SysRoleEntity::getId)
                            .filter(id -> !ownerRoleIdsBeingRemoved.contains(id))
                            .collectList()
                            .flatMap(remainingOwnerRoleIds -> {
                                if (remainingOwnerRoleIds.isEmpty()) {
                                    return Mono.error(new LastOwnerProtectionException());
                                }

                                return sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(remainingOwnerRoleIds)
                                        .map(SysUserRoleEntity::getUserId)
                                        .distinct()
                                        .collectList()
                                        .flatMap(userIds -> {
                                            if (userIds.isEmpty()) {
                                                log.warn(message("log.role.lastOwner.noUsers",
                                                        remainingOwnerRoleIds.size()));
                                                return Mono.error(new LastOwnerProtectionException());
                                            }

                                            return sysUserRepository.countByLockStatusFalseAndDeleteStatusFalseAndIdIn(userIds)
                                                    .flatMap(enabledUserCount -> {
                                                        if (enabledUserCount == 0) {
                                                            log.warn(message("log.role.lastOwner.allDisabled",
                                                                    remainingOwnerRoleIds.size(), userIds.size()));
                                                            return Mono.error(new LastOwnerProtectionException());
                                                        }

                                                        log.debug(message("log.role.lastOwner.passed",
                                                                remainingOwnerRoleIds.size(), enabledUserCount));
                                                        return Mono.empty();
                                                    });
                                        });
                            });
                });
    }

    private Mono<Void> guardFromRead(GuardPlan plan) {
        return sysRoleRepository.findByOwnerStatusTrueAndDeleteStatusFalse()
                .filter(role -> role != null && role.getId() != null)
                .filter(role -> Boolean.TRUE.equals(role.getOwnerStatus())
                        && Boolean.FALSE.equals(role.getDeleteStatus()))
                .map(SysRoleEntity::getId)
                .collectList()
                .flatMap(ownerRoleIds -> {
                    Set<Long> ownerRoleIdSet = new LinkedHashSet<>(ownerRoleIds);
                    if (ownerRoleIdSet.isEmpty()) {
                        return Mono.empty();
                    }
                    return sysUserRoleRepository.findByRoleIdInAndDeleteStatusFalse(new ArrayList<>(ownerRoleIdSet))
                            .filter(link -> link != null && link.getUserId() != null
                                    && link.getRoleId() != null
                                    && ownerRoleIdSet.contains(link.getRoleId()))
                            .map(link -> new OwnerLink(link.getId(), link.getUserId(), link.getRoleId()))
                            .collectList()
                            .flatMap(links -> evaluatePlan(plan, ownerRoleIdSet, links,
                                    this::loadReadUserStates));
                });
    }

    private Mono<Void> guardFromEvents(GuardPlan plan) {
        if (sysRoleDomainRepository == null || sysUserRoleDomainRepository == null
                || sysUserDomainRepository == null || writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("Owner role event repositories are unavailable"));
        }
        return writeLookupQuerySupport.lockOwnerGuard()
                .then(lockGuardTargets(plan))
                .then(Mono.defer(() -> {
                    Mono<java.util.List<SysRoleDomain>> ownerRolesMono = writeLookupQuerySupport.ownerRoles();
                    if (ownerRolesMono == null) {
                        ownerRolesMono = Mono.just(java.util.List.of());
                    }
                    return ownerRolesMono.defaultIfEmpty(java.util.List.of()).flatMap(ownerRoles -> {
                            Set<Long> ownerRoleIds = ownerRoles.stream()
                                    .filter(Objects::nonNull)
                                    .filter(role -> !Boolean.TRUE.equals(role.getDeleteStatus()))
                                    .filter(role -> role.getRoleBasicInfo() != null
                                            && Boolean.TRUE.equals(role.getRoleBasicInfo().roleOwner()))
                                    .map(SysRoleDomain::getRoleId)
                                    .filter(Objects::nonNull)
                                    .map(roleId -> roleId.value())
                                    .filter(Objects::nonNull)
                                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
                            if (ownerRoleIds.isEmpty()) {
                                return Mono.<Void>empty();
                            }
                            Mono<java.util.List<SysUserRoleDomain>> ownerLinksMono =
                                    writeLookupQuerySupport.userRolesByRoles(ownerRoleIds);
                            if (ownerLinksMono == null) {
                                ownerLinksMono = Mono.just(java.util.List.of());
                            }
                            return ownerLinksMono.defaultIfEmpty(java.util.List.of())
                                    .flatMap(links -> {
                                        List<OwnerLink> currentLinks = links.stream()
                                                .filter(Objects::nonNull)
                                                .filter(link -> !Boolean.TRUE.equals(link.getDeleteStatus()))
                                                .filter(link -> link.getRoleId() != null
                                                        && link.getRoleId().value() != null
                                                        && ownerRoleIds.contains(link.getRoleId().value()))
                                                .filter(link -> link.getUserId() != null
                                                        && link.getUserId().value() != null)
                                                .map(link -> new OwnerLink(
                                                        link.getUserRoleId() != null
                                                                ? link.getUserRoleId().value() : null,
                                                        link.getUserId().value(),
                                                        link.getRoleId().value()))
                                                .toList();
                                        return evaluatePlan(plan, ownerRoleIds, currentLinks,
                                                this::loadEventUserStates);
                                    });
                        });
                }));
    }

    private Mono<Void> lockGuardTargets(GuardPlan plan) {
        List<Mono<SysRoleDomain>> roleLoads = plan.removedRoleIds().stream()
                .filter(Objects::nonNull)
                .sorted()
                .map(id -> {
                    Mono<SysRoleDomain> loaded = sysRoleDomainRepository.load(new RoleId(id));
                    return loaded == null ? Mono.<SysRoleDomain>empty() : loaded;
                })
                .toList();
        List<Mono<SysUserRoleDomain>> linkLoads = plan.removedLinkIds().stream()
                .filter(Objects::nonNull)
                .sorted()
                .map(id -> {
                    Mono<SysUserRoleDomain> loaded = sysUserRoleDomainRepository.load(new UserRoleId(id));
                    return loaded == null ? Mono.<SysUserRoleDomain>empty() : loaded;
                })
                .toList();
        return Flux.concat(roleLoads).collectList()
                .flatMap(roles -> Flux.concat(linkLoads).collectList()
                        .map(links -> buildGuardLockTargets(plan, roles, links)))
                .flatMap(this::lockOrderedTargets);
    }

    private List<LockTarget> buildGuardLockTargets(GuardPlan plan, List<SysRoleDomain> roles,
                                                    List<SysUserRoleDomain> links) {
        List<LockTarget> targets = new ArrayList<>();
        plan.removedRoleIds().forEach(id -> addMarker(targets, TYPE_SYS_ROLE, id));
        targets.add(LockTarget.query(TYPE_SYS_ROLE, "ROLE_OWNER", "1"));
        roles.stream()
                .filter(Objects::nonNull)
                .filter(role -> role.getRoleBasicInfo() != null)
                .map(role -> role.getRoleBasicInfo().roleCode())
                .filter(Objects::nonNull)
                .forEach(code -> addQuery(targets, TYPE_SYS_ROLE, "ROLE_CODE", code));
        plan.invalidatedUserIds().forEach(id -> addMarker(targets, TYPE_SYS_USER, id));
        plan.replacedUserRoleIds().keySet().forEach(id -> addMarker(targets, TYPE_SYS_USER, id));
        plan.removedLinkIds().forEach(id -> addMarker(targets, TYPE_SYS_USER_ROLE, id));
        plan.removedRoleIds().forEach(id -> addQuery(targets, TYPE_SYS_USER_ROLE, "ROLE", id));
        links.stream()
                .filter(Objects::nonNull)
                .forEach(link -> {
                    if (link.getRoleId() != null) {
                        addQuery(targets, TYPE_SYS_USER_ROLE, "ROLE", link.getRoleId().value());
                    }
                    if (link.getUserId() != null) {
                        addQuery(targets, TYPE_SYS_USER_ROLE, "USER", link.getUserId().value());
                    }
                });
        plan.replacedUserRoleIds().forEach((userId, desiredRoleIds) -> {
            addQuery(targets, TYPE_SYS_USER_ROLE, "USER", userId);
            if (desiredRoleIds != null) {
                desiredRoleIds.forEach(roleId -> addQuery(targets, TYPE_SYS_USER_ROLE, "ROLE", roleId));
            }
        });
        plan.invalidatedUserIds().forEach(id -> addQuery(targets, TYPE_SYS_USER_ROLE, "USER", id));
        return targets;
    }

    private Mono<Void> lockOrderedTargets(List<LockTarget> targets) {
        if (targets == null || targets.isEmpty()) {
            return Mono.empty();
        }
        List<LockTarget> sorted = targets.stream()
                .filter(target -> target != null && target.entityType() != null
                        && target.lookupType() != null && target.lookupKey() != null
                        && target.entityId() != null)
                .filter(target -> !"ENTITY".equals(target.lookupType()) || target.entityId() > 0)
                .distinct()
                .sorted(Comparator.comparing(LockTarget::entityType)
                        .thenComparing(LockTarget::lookupType)
                        .thenComparing(LockTarget::lookupKey)
                        .thenComparing(LockTarget::entityId))
                .toList();
        return Flux.fromIterable(sorted)
                .concatMap(target -> {
                    Mono<Void> lock = "ENTITY".equals(target.lookupType())
                            ? writeLookupQuerySupport.lockEntityMarker(target.entityType(), target.entityId())
                            : writeLookupQuerySupport.lockQueryKey(target.entityType(), target.lookupType(),
                            target.lookupKey());
                    return lock == null ? Mono.empty() : lock;
                })
                .then();
    }

    private static void addMarker(List<LockTarget> targets, String entityType, Long entityId) {
        if (entityId != null && entityId > 0) {
            targets.add(LockTarget.marker(entityType, entityId));
        }
    }

    private static void addQuery(List<LockTarget> targets, String entityType, String lookupType, Object lookupKey) {
        if (lookupKey != null && !String.valueOf(lookupKey).isBlank()) {
            targets.add(LockTarget.query(entityType, lookupType, lookupKey));
        }
    }

    private Mono<Void> evaluatePlan(GuardPlan plan, Set<Long> ownerRoleIds, List<OwnerLink> currentLinks,
                                    Function<Set<Long>, Mono<Map<Long, UserState>>> userStateLoader) {
        Set<Long> removedOwnerRoleIds = new LinkedHashSet<>(ownerRoleIds);
        removedOwnerRoleIds.retainAll(plan.removedRoleIds());
        Set<Long> remainingOwnerRoleIds = new LinkedHashSet<>(ownerRoleIds);
        remainingOwnerRoleIds.removeAll(plan.removedRoleIds());
        if (!removedOwnerRoleIds.isEmpty() && remainingOwnerRoleIds.isEmpty()) {
            log.warn(message("log.role.lastOwner.all", (long) ownerRoleIds.size()));
            return Mono.error(new LastOwnerProtectionException());
        }
        if (ownerRoleIds.isEmpty()) {
            return Mono.empty();
        }

        List<OwnerLink> afterLinks = new ArrayList<>();
        for (OwnerLink link : currentLinks) {
            if (plan.removedRoleIds().contains(link.roleId())) {
                continue;
            }
            if (plan.removedLinkIds().contains(link.linkId())) {
                continue;
            }
            if (plan.replacedUserRoleIds().containsKey(link.userId())) {
                continue;
            }
            afterLinks.add(link);
        }
        plan.replacedUserRoleIds().forEach((userId, desiredRoleIds) -> {
            for (Long desiredRoleId : desiredRoleIds) {
                if (remainingOwnerRoleIds.contains(desiredRoleId)) {
                    afterLinks.add(new OwnerLink(null, userId, desiredRoleId));
                }
            }
        });

        Set<Long> candidateUserIds = new LinkedHashSet<>();
        currentLinks.stream().map(OwnerLink::userId).filter(Objects::nonNull).forEach(candidateUserIds::add);
        afterLinks.stream().map(OwnerLink::userId).filter(Objects::nonNull).forEach(candidateUserIds::add);
        return userStateLoader.apply(candidateUserIds)
                .flatMap(userStates -> {
                    Predicate<Long> stateEnabled = userId -> userId != null
                            && userStates.getOrDefault(userId, new UserState(userId, false)).enabled();
                    Predicate<Long> afterEnabled = userId -> stateEnabled.test(userId)
                            && !plan.invalidatedUserIds().contains(userId);
                    boolean beforeValid = currentLinks.stream().anyMatch(link -> stateEnabled.test(link.userId()));
                    boolean afterValid = afterLinks.stream().anyMatch(link -> afterEnabled.test(link.userId()));
                    if (afterValid) {
                        long enabledCount = afterLinks.stream()
                                .filter(link -> afterEnabled.test(link.userId()))
                                .map(OwnerLink::userId)
                                .distinct()
                                .count();
                        log.debug(message("log.role.lastOwner.passed",
                                (long) remainingOwnerRoleIds.size(), enabledCount));
                        return Mono.empty();
                    }
                    if (!beforeValid && removedOwnerRoleIds.isEmpty()) {
                        return Mono.empty();
                    }
                    if (afterLinks.isEmpty()) {
                        log.warn(message("log.role.lastOwner.noUsers", (long) remainingOwnerRoleIds.size()));
                    } else {
                        long candidateUsers = afterLinks.stream()
                                .map(OwnerLink::userId)
                                .filter(Objects::nonNull)
                                .distinct()
                                .count();
                        log.warn(message("log.role.lastOwner.allDisabled",
                                (long) remainingOwnerRoleIds.size(), candidateUsers));
                    }
                    return Mono.error(new LastOwnerProtectionException());
                });
    }

    private Mono<Map<Long, UserState>> loadEventUserStates(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Mono.just(Map.of());
        }
        Mono<java.util.List<SysUserDomain>> usersMono = writeLookupQuerySupport.usersByIds(userIds);
        if (usersMono == null) {
            usersMono = Mono.just(java.util.List.of());
        }
        return usersMono.defaultIfEmpty(java.util.List.of())
                .map(users -> {
                    Map<Long, UserState> states = new HashMap<>();
                    for (SysUserDomain user : users) {
                        if (user == null || user.getUserId() == null || user.getUserId().value() == null) {
                            continue;
                        }
                        Long userId = user.getUserId().value();
                        boolean enabled = !Boolean.TRUE.equals(user.getDeleteStatus())
                                && user.getAccount() != null
                                && Boolean.FALSE.equals(user.getAccount().getLockStatus());
                        states.put(userId, new UserState(userId, enabled));
                    }
                    return states;
                });
    }

    private Mono<Map<Long, UserState>> loadReadUserStates(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Mono.just(Map.of());
        }
        return sysUserRepository.findAllById(userIds)
                .filter(user -> user != null && user.getId() != null)
                .map(user -> new UserState(user.getId(),
                        !Boolean.TRUE.equals(user.getDeleteStatus())
                                && Boolean.FALSE.equals(user.getLockStatus())))
                .collectMap(UserState::userId, Function.identity());
    }

    private Set<Long> normalizeIds(Collection<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return Set.of();
        }
        return rawIds.stream()
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }

    private record GuardPlan(Set<Long> removedRoleIds,
                             Set<Long> invalidatedUserIds,
                             Map<Long, Set<Long>> replacedUserRoleIds,
                             Set<Long> removedLinkIds) {
        boolean isEmpty() {
            return removedRoleIds.isEmpty() && invalidatedUserIds.isEmpty()
                    && replacedUserRoleIds.isEmpty() && removedLinkIds.isEmpty();
        }
    }

    private record OwnerLink(Long linkId, Long userId, Long roleId) {
    }

    private record UserState(Long userId, boolean enabled) {
    }

    private record LockTarget(String entityType, String lookupType, String lookupKey, Long entityId) {
        static LockTarget query(String entityType, String lookupType, Object lookupKey) {
            return new LockTarget(entityType, lookupType, String.valueOf(lookupKey), 0L);
        }

        static LockTarget marker(String entityType, Long entityId) {
            return new LockTarget(entityType, "ENTITY", "1", entityId);
        }
    }
}
