package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EntityGroupResolver {

    private static final int MENU_TYPE_PAGE = 2;

    private static final int MENU_TYPE_BUTTON = 3;

    private static final char PERMISSION_SEPARATOR = ':';

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    @Autowired(required = false)
    private MessageSource messageSource;

    public record PageGroup(String entityGroup, Set<String> apis) {
    }

    public record ApiOwner(Long pageId, String entityGroup) {
    }

    public static String groupOfPermission(String permission) {
        if (permission == null) {
            return null;
        }
        String code = permission.trim();
        if (code.isEmpty()) {
            return null;
        }
        int first = code.indexOf(PERMISSION_SEPARATOR);
        if (first <= 0) {
            return null;
        }
        int second = code.indexOf(PERMISSION_SEPARATOR, first + 1);
        if (second < 0) {
            return null;
        }
        String group = code.substring(0, second).trim();
        return group.isEmpty() ? null : group;
    }

    public static String normalizeApi(String apiPath) {
        if (apiPath == null) {
            return null;
        }
        String path = apiPath.trim();
        if (path.isEmpty()) {
            return null;
        }
        int space = path.indexOf(' ');
        if (space > 0 && path.substring(0, space).matches("(?i)GET|POST|PUT|DELETE|PATCH")) {
            path = path.substring(space + 1).trim();
        }
        return path;
    }

    public Mono<List<PageGroup>> entityGroups(Long pageId) {
        return loadButtons(pageId)
                .collectList()
                .map(buttons -> {
                    Map<String, Set<String>> apisByGroup = new TreeMap<>();
                    for (SysMenuEntity button : buttons) {
                        String group = groupOfPermission(button.getPermission());
                        if (group == null) {
                            continue;
                        }
                        Set<String> apis = apisByGroup.computeIfAbsent(group, key -> new TreeSet<>());
                        String api = normalizeApi(button.getApi());
                        if (api != null) {
                            apis.add(api);
                        }
                    }
                    return apisByGroup.entrySet().stream()
                            .map(entry -> new PageGroup(entry.getKey(), Collections.unmodifiableSet(entry.getValue())))
                            .toList();
                });
    }

    public Mono<Map<String, String>> apiGroupIndex(Long pageId) {
        return loadButtons(pageId)
                .collectList()
                .map(buttons -> {
                    Map<String, String> index = new LinkedHashMap<>();
                    for (SysMenuEntity button : sortedById(buttons)) {
                        String group = groupOfPermission(button.getPermission());
                        if (group == null) {
                            continue;
                        }
                        String api = normalizeApi(button.getApi());
                        if (api == null) {
                            continue;
                        }
                        String existing = index.putIfAbsent(api, group);
                        if (existing != null && !existing.equals(group)) {
                            log.warn(message("log.permissionColumn.entityGroup.multiGroup",
                                    api, existing, group));
                        }
                    }
                    return index;
                });
    }

    public Mono<ApiOwner> resolveByApi(String api) {
        String normalized = normalizeApi(api);
        if (normalized == null) {
            return Mono.empty();
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("api").is(normalized)
                        .and("menuType").is(MENU_TYPE_BUTTON).and("deleteStatus").is(false)))
                .all()
                .collectList()
                .flatMap(buttons -> {
                    if (buttons.isEmpty()) {
                        return Mono.empty();
                    }
                    Set<Long> pageIds = buttons.stream()
                            .map(SysMenuEntity::getParentId)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toCollection(LinkedHashSet::new));
                    if (pageIds.size() != 1) {
                        log.warn(message("log.permissionColumn.entityGroup.multiPage", normalized, pageIds.size()));
                        return Mono.empty();
                    }
                    Long pageId = pageIds.iterator().next();
                    Set<String> groups = buttons.stream()
                            .map(button -> groupOfPermission(button.getPermission()))
                            .filter(Objects::nonNull)
                            .collect(Collectors.toCollection(LinkedHashSet::new));
                    if (groups.size() != 1) {
                        return Mono.empty();
                    }
                    String group = groups.iterator().next();
                    return isLivePage(pageId).map(ownerPageId -> new ApiOwner(ownerPageId, group));
                });
    }

    public boolean isOrphanGroup(String entityGroup, Set<String> derivedGroups) {
        if (entityGroup == null || entityGroup.isBlank()) {
            return true;
        }
        if (derivedGroups == null || derivedGroups.isEmpty()) {
            return true;
        }
        return !derivedGroups.contains(entityGroup.trim());
    }

    private Flux<SysMenuEntity> loadButtons(Long pageId) {
        if (pageId == null) {
            return Flux.empty();
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("parentId").is(pageId)
                        .and("menuType").is(MENU_TYPE_BUTTON).and("deleteStatus").is(false)))
                .all();
    }

    private Mono<Long> isLivePage(Long pageId) {
        if (pageId == null) {
            return Mono.empty();
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("id").is(pageId)
                        .and("menuType").is(MENU_TYPE_PAGE).and("deleteStatus").is(false)))
                .all()
                .collectList()
                .flatMap(pages -> pages.size() == 1 ? Mono.just(pageId) : Mono.empty());
    }

    private List<SysMenuEntity> sortedById(List<SysMenuEntity> buttons) {
        return buttons.stream()
                .sorted(Comparator.comparing(SysMenuEntity::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
