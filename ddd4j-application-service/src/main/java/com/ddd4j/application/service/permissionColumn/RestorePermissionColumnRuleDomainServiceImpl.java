package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.permissionColumn.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestorePermissionColumnRuleDomainServiceImpl implements RestorePermissionColumnRuleDomainService {

    private final PermissionColumnRuleDomainRepository domainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> domainRepository.load(new PermissionColumnRuleId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return domainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency())
                .then();
    }
}
