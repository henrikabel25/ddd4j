package com.ddd4j.application.service.permissionMenu;

import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MenuIdFromRequestPathResolver {

    private static final int MENU_TYPE_PAGE = 2;

    private static final int MENU_TYPE_BUTTON = 3;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    public Mono<Long> resolve(String requestPath) {
        String api = normalize(requestPath);
        if (api == null) {
            return Mono.empty();
        }
        return loadButtons(api)
                .collectList()
                .flatMap(buttons -> {
                    Long pageId = onlyParentId(api, buttons);
                    return pageId == null ? Mono.empty() : requireLivePage(pageId);
                });
    }

    public static String normalize(String requestPath) {
        if (requestPath == null) {
            return null;
        }
        String api = requestPath.trim();
        return api.isEmpty() ? null : api;
    }

    public static Long onlyParentId(String api, List<SysMenuEntity> buttons) {
        Set<Long> parentIds = buttons.stream()
                .map(SysMenuEntity::getParentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (parentIds.isEmpty()) {
            return null;
        }
        if (parentIds.size() > 1) {
            log.warn("api {} belongs to {} parent nodes, single-parent premise broken, treated as unresolved (no coordinate guessing)",
                    api, parentIds.size());
            return null;
        }
        return parentIds.iterator().next();
    }

    private Flux<SysMenuEntity> loadButtons(String api) {
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("api").is(api)
                        .and("menuType").is(MENU_TYPE_BUTTON)
                        .and("deleteStatus").is(false)))
                .all();
    }

    private Mono<Long> requireLivePage(Long pageId) {
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("id").is(pageId)
                        .and("menuType").is(MENU_TYPE_PAGE)
                        .and("deleteStatus").is(false)))
                .exists()
                .flatMap(live -> live ? Mono.just(pageId) : Mono.empty());
    }
}
