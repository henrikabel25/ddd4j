package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Slf4j
@Service
@RequiredArgsConstructor
public class StaleRulesCommandService {

    private final PermissionColumnRuleRepository repository;
    private final ScanBaseline scanBaseline;

    public Mono<Void> deleteStaleRules(String targetClass) {
        if (scanBaseline.knownClassNames().contains(targetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(targetClass));
        }

        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> {
                    log.info("删除失效规则：targetClass={}, operator={}", targetClass, authUser.getUsername());
                    return repository.findByTargetClassAndDeleteStatus(targetClass, false)
                            .flatMap(repository::delete)
                            .then();
                });
    }

    public Mono<Void> migrateStaleRules(String oldTargetClass, String newTargetClass) {
        if (scanBaseline.knownClassNames().contains(oldTargetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(oldTargetClass));
        }

        if (!scanBaseline.knownClassNames().contains(newTargetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(newTargetClass));
        }

        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> {
                    log.info("迁移失效规则：{} → {}, operator={}", oldTargetClass, newTargetClass, authUser.getUsername());
                    return repository.findByTargetClassAndDeleteStatus(oldTargetClass, false)
                            .flatMap(rule -> {
                                rule.setTargetClass(newTargetClass);
                                return repository.save(rule);
                            })
                            .then();
                });
    }
}
