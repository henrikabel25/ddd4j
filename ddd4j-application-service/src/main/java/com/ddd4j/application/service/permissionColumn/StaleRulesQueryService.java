package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.permissionColumn.dto.StaleRulesView;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StaleRulesQueryService {

    private final PermissionColumnRuleRepository repository;
    private final ScanBaseline scanBaseline;
    private final ColumnConsoleScopeGuard consoleScopeGuard;

    public Mono<List<StaleRulesView>> queryStaleRules() {
        return consoleScopeGuard.isOwner().flatMap(owner -> owner ? doQuery() : Mono.just(List.of()));
    }

    private Mono<List<StaleRulesView>> doQuery() {
        return repository.findAll()
                .filter(rule -> !rule.getDeleteStatus())
                .map(PermissionColumnRuleEntity::getTargetClass)
                .distinct()
                .collectList()
                .map(actualClasses -> {
                    Set<String> staleClasses = scanBaseline.findStaleClasses(actualClasses);
                    return staleClasses.stream()
                            .map(tc -> {
                                StaleRulesView view = new StaleRulesView();
                                view.setTargetClass(tc);
                                view.setRuleCount(0L);
                                return view;
                            })
                            .collect(Collectors.toList());
                });
    }
}
