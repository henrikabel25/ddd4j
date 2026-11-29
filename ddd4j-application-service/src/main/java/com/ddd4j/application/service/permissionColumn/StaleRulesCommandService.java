package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class StaleRulesCommandService {

    private final PermissionColumnRuleRepository repository;
    private final ScanBaseline scanBaseline;

    @Autowired(required = false)
    private MessageSource messageSource;

    public Mono<Void> deleteStaleRules(String targetClass) {
        if (scanBaseline.knownClassNames().contains(targetClass)) {
            return Mono.error(new PermissionColumnTargetClassInvalidException(targetClass));
        }

        return ReactiveSecurityUtils.getCurrentUser()
                .flatMap(authUser -> {
                    log.info(message("log.permissionColumn.stale.deleted", targetClass, authUser.getUsername()));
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
                    log.info(message("log.permissionColumn.stale.migrated", oldTargetClass, newTargetClass,
                            authUser.getUsername()));
                    return repository.findByTargetClassAndDeleteStatus(oldTargetClass, false)
                            .flatMap(rule -> {
                                rule.setTargetClass(newTargetClass);
                                return repository.save(rule);
                            })
                            .then();
                });
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }
}
