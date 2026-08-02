package com.ddd4j.application.service.gen;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.gen.GenTemplateDomainRepository;
import com.ddd4j.domain.gen.RestoreGenTemplateDomainService;
import com.ddd4j.domain.gen.TemplateId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreGenTemplateDomainServiceImpl implements RestoreGenTemplateDomainService {

    private final GenTemplateDomainRepository genTemplateDomainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> genTemplateDomainRepository.load(new TemplateId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return genTemplateDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency())
                .then();
    }
}
