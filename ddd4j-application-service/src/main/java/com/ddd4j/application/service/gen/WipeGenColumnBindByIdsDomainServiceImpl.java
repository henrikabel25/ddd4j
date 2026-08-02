package com.ddd4j.application.service.gen;

import com.ddd4j.domain.gen.WipeGenColumnBindByIdsDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.GenColumnBindRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeGenColumnBindByIdsDomainServiceImpl implements WipeGenColumnBindByIdsDomainService {

    private final GenColumnBindRepository genColumnBindRepository;

    @Override
    public Mono<Void> wipeByIds(List<Long> ids) {
        return genColumnBindRepository.deleteAllById(ids);
    }
}
