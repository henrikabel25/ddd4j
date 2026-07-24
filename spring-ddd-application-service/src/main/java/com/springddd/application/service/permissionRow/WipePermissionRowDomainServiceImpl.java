package com.springddd.application.service.permissionRow;

import com.springddd.domain.permissionRow.WipePermissionRowDomainService;
import com.springddd.infrastructure.persistence.r2dbc.PermissionRowRepository;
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