package com.springddd.application.service.permissionRow;

import com.springddd.domain.auth.ReactiveSecurityUtils;
import com.springddd.domain.permissionRow.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class DeletePermissionRowDomainServiceImpl implements DeletePermissionRowDomainService {

    private final PermissionRowDomainRepository domainRepository;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> domainRepository.load(new PermissionRowId(id))
                        .flatMap(domain -> {
                            domain.delete();
                            return domainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency())
                .then();
    }
}
