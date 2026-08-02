package com.ddd4j.application.service.gen;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.gen.ColumnBindId;
import com.ddd4j.domain.gen.GenColumnBindDomainRepository;
import com.ddd4j.domain.gen.RestoreGenColumnBindDomainService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreGenColumnBindDomainServiceImpl implements RestoreGenColumnBindDomainService {

    private final GenColumnBindDomainRepository domainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> domainRepository.load(new ColumnBindId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return domainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then();
    }
}
