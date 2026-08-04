package com.ddd4j.application.service.permissionRow;

import com.ddd4j.domain.permissionRow.WipePermissionRowDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipePermissionRowDomainServiceImpl implements WipePermissionRowDomainService {

    private final PermissionRowRepository repository;

    @Override
    public Mono<Void> wipeByIds(List<Long> ids) {
        return repository.deleteAllById(ids);
    }
}