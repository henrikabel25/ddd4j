package com.ddd4j.application.service.dict;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.dict.DictId;
import com.ddd4j.domain.dict.RestoreSysDictByIdDomainService;
import com.ddd4j.domain.dict.SysDictDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreSysDictByIdDomainServiceImpl implements RestoreSysDictByIdDomainService {

    private final SysDictDomainRepository sysDictDomainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysDictDomainRepository.load(new DictId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return sysDictDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then();
    }
}
