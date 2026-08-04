package com.ddd4j.application.service.gen;

import com.ddd4j.domain.gen.WipeGenTemplateDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.GenTemplateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeGenTemplateDomainServiceImpl implements WipeGenTemplateDomainService {

    private final GenTemplateRepository genTemplateRepository;

    @Override
    public Mono<Void> wipeByIds(List<Long> ids) {
        return genTemplateRepository.deleteAllById(ids);
    }
}
