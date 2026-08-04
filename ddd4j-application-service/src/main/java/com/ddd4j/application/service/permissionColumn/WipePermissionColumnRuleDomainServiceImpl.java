package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipePermissionColumnRuleDomainServiceImpl implements WipePermissionColumnRuleDomainService {

    private final PermissionColumnRuleRepository repository;

    @Override
    public Mono<Void> wipeByIds(List<Long> ids) {
        return repository.deleteAllById(ids);
    }
}