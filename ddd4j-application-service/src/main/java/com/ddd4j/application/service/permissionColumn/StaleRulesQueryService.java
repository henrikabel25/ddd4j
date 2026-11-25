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

    /**
     * 查询所有失效规则（按 target_class 分组统计）。
     */
    public Mono<List<StaleRulesView>> queryStaleRules() {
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
                                // 后续可优化：按需查询每个类的规则数量
                                view.setRuleCount(0L); // 暂时返回 0，前端只关心是否存在
                                return view;
                            })
                            .collect(Collectors.toList());
                });
    }
}
