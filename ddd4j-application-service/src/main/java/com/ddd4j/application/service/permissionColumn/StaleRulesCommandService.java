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

    /**
     * 删除指定失效数据类的所有规则（物理删除）。
     */
    public Mono<Void> deleteStaleRules(String targetClass) {
        // 校验：targetClass 必须是失效的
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

    /**
     * 迁移失效规则到新的数据类（批量更新 target_class）。
     */
    public Mono<Void> migrateStaleRules(String oldTargetClass, String newTargetClass) {
        // 校验：oldTargetClass 必须是失效的
        if (scanBaseline.knownClassNames().contains(oldTargetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(oldTargetClass));
        }

        // 校验：newTargetClass 必须是有效的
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
