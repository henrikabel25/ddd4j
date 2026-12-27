package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.common.WriteLookupQuerySupport;
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.menu.SysMenuDomain;
import com.ddd4j.domain.menu.SysMenuDomainRepository;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * D21 upper bound for non-owner operators: configurable classes = classes behind menus the
 * operator can enter; configurable fields = fields the operator can see themselves.
 */
@Component
@RequiredArgsConstructor
public class ColumnConsoleScopeGuard {

    private static final int MENU_TYPE_PAGE = 2;

    private final ScanBaseline scanBaseline;

    private final SysMenuRepository sysMenuRepository;

    private final MenuScopeValidator menuScopeValidator;

    private final OwnerRoleChecker ownerRoleChecker;

    private final ColumnScopeResolver columnScopeResolver;

    @Autowired(required = false)
    private SysMenuDomainRepository sysMenuDomainRepository;

    @Autowired(required = false)
    private WriteLookupQuerySupport writeLookupQuerySupport;

    public Mono<Boolean> isOwner() {
        return ReactiveSecurityUtils.getCurrentUserId()
                .onErrorResume(AccessDeniedException.class, e -> Mono.empty())
                .flatMap(ownerRoleChecker::hasOwnerRole)
                .defaultIfEmpty(false);
    }

    /** Data classes behind page menus granted to the current operator. */
    public Mono<Set<String>> accessibleClasses() {
        return pageMenuIdsByComponent()
                .flatMap(byComponent -> menuScopeValidator
                        .authorizedMenuIdsForCurrentUser(byComponent.values())
                        .map(authorized -> classesOfAuthorizedPages(byComponent, authorized)));
    }

    public Mono<Void> requireClassAccess(String targetClass) {
        String className = normalize(targetClass);
        return accessibleClasses()
                .flatMap(classes -> classes.contains(className)
                        ? Mono.<Void>empty()
                        : Mono.error(new MenuPermissionDeniedException()));
    }

    /** Field names of the class as the current operator can see them (own READ exclusions removed). */
    public Mono<Set<String>> visibleFields(String targetClass) {
        String className = normalize(targetClass);
        return visibleFields(List.of(className)).map(map -> map.getOrDefault(className, Set.of()));
    }

    public Mono<Map<String, Set<String>>> visibleFields(Collection<String> classNames) {
        Set<String> classes = new LinkedHashSet<>();
        if (classNames != null) {
            classNames.stream().filter(name -> name != null && !name.isBlank())
                    .map(String::trim).forEach(classes::add);
        }
        Map<String, Set<String>> all = baselineFields(classes);
        if (classes.isEmpty()) {
            return Mono.just(all);
        }
        return ReactiveSecurityUtils.getCurrentUserId()
                .flatMap(columnScopeResolver::loadSubjects)
                .flatMap(subjects -> columnScopeResolver.resolveRead(subjects, classes))
                .map(scope -> {
                    Map<String, Set<String>> visible = new LinkedHashMap<>();
                    all.forEach((className, fields) -> {
                        Set<String> remaining = new LinkedHashSet<>(fields);
                        remaining.removeAll(scope.hiddenFields(className));
                        visible.put(className, remaining);
                    });
                    return visible;
                })
                .defaultIfEmpty(all);
    }

    public Set<String> baselineFields(String targetClass) {
        return scanBaseline.scanned(targetClass).map(ScannedClass::fieldNamesAsSet).orElse(Set.of());
    }

    public Set<String> hiddenFields(String targetClass, Set<String> visible) {
        Set<String> hidden = new LinkedHashSet<>(baselineFields(targetClass));
        hidden.removeAll(visible == null ? Set.of() : visible);
        return hidden;
    }

    private Map<String, Set<String>> baselineFields(Collection<String> classNames) {
        Map<String, Set<String>> fields = new LinkedHashMap<>();
        for (String className : classNames) {
            fields.put(className, baselineFields(className));
        }
        return fields;
    }

    private Mono<Map<String, Long>> pageMenuIdsByComponent() {
        return Mono.deferContextual(context -> DataSourceRoute.isWrite(context)
                ? pageMenuIdsByComponentFromEvents()
                : pageMenuIdsByComponentFromRead());
    }

    private Mono<Map<String, Long>> pageMenuIdsByComponentFromRead() {
        return sysMenuRepository.findByMenuTypeAndDeleteStatus(MENU_TYPE_PAGE, false)
                .collectList()
                .map(menus -> {
                    Map<String, Long> byComponent = new LinkedHashMap<>();
                    for (SysMenuEntity menu : menus) {
                        if (menu.getComponent() != null) {
                            byComponent.putIfAbsent(normalizePagePath(menu.getComponent()), menu.getId());
                        }
                    }
                    return byComponent;
                });
    }

    private Mono<Map<String, Long>> pageMenuIdsByComponentFromEvents() {
        if (sysMenuDomainRepository == null || writeLookupQuerySupport == null) {
            return Mono.error(new IllegalStateException("System menu event repository is unavailable"));
        }
        Set<String> rawComponents = new LinkedHashSet<>();
        for (String pagePath : scanBaseline.pagePaths()) {
            if (pagePath == null) {
                continue;
            }
            String normalized = normalizePagePath(pagePath);
            if (!normalized.isEmpty()) {
                rawComponents.add(pagePath);
                rawComponents.add(normalized);
                rawComponents.add(normalized + "/index");
            }
        }
        if (rawComponents.isEmpty()) {
            return Mono.just(Map.of());
        }
        return Flux.fromIterable(rawComponents)
                .concatMap(writeLookupQuerySupport::menusByComponent)
                .flatMapIterable(list -> list)
                .map(SysMenuDomain::getMenuId)
                .filter(java.util.Objects::nonNull)
                .map(id -> id.value())
                .filter(java.util.Objects::nonNull)
                .collectList()
                .flatMap(writeLookupQuerySupport::menusByIds)
                .map(domains -> {
                    Map<String, Long> byComponent = new LinkedHashMap<>();
                    for (SysMenuDomain menu : domains) {
                        if (Boolean.TRUE.equals(menu.getDeleteStatus())
                                || menu.getMenuId() == null || menu.getMenuId().value() == null) {
                            continue;
                        }
                        if (menu.getMenuExtendInfo() == null
                                || !Integer.valueOf(MENU_TYPE_PAGE).equals(menu.getMenuExtendInfo().menuType())) {
                            continue;
                        }
                        String component = menu.getMenu() == null ? null : menu.getMenu().component();
                        if (component != null) {
                            byComponent.putIfAbsent(normalizePagePath(component), menu.getMenuId().value());
                        }
                    }
                    return byComponent;
                });
    }

    private Set<String> classesOfAuthorizedPages(Map<String, Long> byComponent, Set<Long> authorizedMenuIds) {
        Set<Long> granted = authorizedMenuIds == null ? Set.of() : authorizedMenuIds;
        Set<String> classes = new LinkedHashSet<>();
        for (ScannedClass scanned : scanBaseline.current().sortedClasses()) {
            boolean grantedPage = scanned.pagePaths().stream()
                    .map(ColumnConsoleScopeGuard::normalizePagePath)
                    .map(byComponent::get)
                    .anyMatch(id -> id != null && granted.contains(id));
            if (grantedPage) {
                classes.add(scanned.className());
            }
        }
        return classes;
    }

    /**
     * Controller request paths lack the page suffix while page menu components carry it:
     * "/sys/user" vs "/sys/user/index".
     */
    private static String normalizePagePath(String pagePath) {
        if (pagePath == null) {
            return "";
        }
        String path = pagePath.trim();
        return path.endsWith("/index") ? path.substring(0, path.length() - "/index".length()) : path;
    }

    private static String normalize(String targetClass) {
        return targetClass == null ? "" : targetClass.trim();
    }
}