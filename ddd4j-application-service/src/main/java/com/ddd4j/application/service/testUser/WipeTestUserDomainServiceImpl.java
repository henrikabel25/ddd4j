package com.ddd4j.application.service.testUser;

import com.ddd4j.domain.testUser.WipeTestUserDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.TestUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeTestUserDomainServiceImpl implements WipeTestUserDomainService {

    private final TestUserRepository repository;

    @Override
    public Mono<Void> wipeByIds(List<Long> ids) {
        return repository.deleteAllById(ids);
    }
}