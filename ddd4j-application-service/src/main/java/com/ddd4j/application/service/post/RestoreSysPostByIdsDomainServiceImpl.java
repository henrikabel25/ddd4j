package com.ddd4j.application.service.post;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.post.PostId;
import com.ddd4j.domain.post.RestoreSysPostByIdsDomainService;
import com.ddd4j.domain.post.SysPostDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreSysPostByIdsDomainServiceImpl implements RestoreSysPostByIdsDomainService {

    private final SysPostDomainRepository sysPostDomainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysPostDomainRepository.load(new PostId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return sysPostDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then();
    }
}
