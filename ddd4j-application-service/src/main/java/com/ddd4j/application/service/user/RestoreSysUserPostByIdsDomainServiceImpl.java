package com.ddd4j.application.service.user;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.user.RestoreSysUserPostByIdsDomainService;
import com.ddd4j.domain.user.UserPostId;
import com.ddd4j.domain.user.SysUserPostDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreSysUserPostByIdsDomainServiceImpl implements RestoreSysUserPostByIdsDomainService {

    private final SysUserPostDomainRepository sysUserPostDomainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysUserPostDomainRepository.load(new UserPostId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return sysUserPostDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then();
    }
}
