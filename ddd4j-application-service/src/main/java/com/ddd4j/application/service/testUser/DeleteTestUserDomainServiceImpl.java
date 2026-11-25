package com.ddd4j.application.service.testUser;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.testUser.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class DeleteTestUserDomainServiceImpl implements DeleteTestUserDomainService {

    private final TestUserDomainRepository domainRepository;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> domainRepository.load(new TestUserId(id))
                        .flatMap(domain -> {
                            domain.delete();
                            return domainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency())
                .then();
    }
}
