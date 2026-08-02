package com.ddd4j.application.service.dict;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.dict.DictItemId;
import com.ddd4j.domain.dict.RestoreSysDictItemByIdDomainService;
import com.ddd4j.domain.dict.SysDictItemDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreSysDictItemByIdDomainServiceImpl implements RestoreSysDictItemByIdDomainService {

    private final SysDictItemDomainRepository sysDictItemDomainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysDictItemDomainRepository.load(new DictItemId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return sysDictItemDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then();
    }
}
