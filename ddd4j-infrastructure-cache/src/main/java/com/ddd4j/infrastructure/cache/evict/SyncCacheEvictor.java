package com.ddd4j.infrastructure.cache.evict;

import com.ddd4j.domain.event.EventCacheEvictor;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class SyncCacheEvictor implements EventCacheEvictor {

    private static final Map<String, List<String>> TABLE_PATTERNS = Map.ofEntries(
            Map.entry("sys_post", List.of("col:scope:*", "row:scope:*")),
            Map.entry("sys_user", authPatterns()),
            Map.entry("sys_user_role", authPatterns()),
            Map.entry("sys_user_post", authPatterns()),
            Map.entry("sys_role", authPatterns()),
            Map.entry("sys_menu", authPatterns()),
            Map.entry("permission_row", authPatterns()),
            Map.entry("permission_scope", authPatterns()),
            Map.entry("permission_column", authPatterns())
    );

    private static List<String> authPatterns() {
        return List.of("col:scope:*", "row:scope:*", "user:*:menuWithPermissions",
                "user:*:menuWithoutPermissions", "auth:user:detail:*");
    }

    private final ReactiveRedisCacheHelper cacheHelper;

    @Override
    public Mono<Void> evict(String businessTable) {
        List<String> patterns = TABLE_PATTERNS.getOrDefault(businessTable, List.of());
        if (patterns.isEmpty()) {
            return Mono.empty();
        }
        return Flux.fromIterable(patterns)
                .concatMap(pattern -> cacheHelper.deleteCache(pattern)
                        .onErrorResume(error -> {
                            log.warn("[EVENT-CACHE] clear {} for {} failed: {}",
                                    pattern, businessTable, error.getMessage());
                            return Mono.empty();
                        }))
                .then();
    }
}
