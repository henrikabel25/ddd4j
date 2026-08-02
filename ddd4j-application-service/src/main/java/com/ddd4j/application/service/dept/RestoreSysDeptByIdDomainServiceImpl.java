package com.ddd4j.application.service.dept;

import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.dept.DeptId;
import com.ddd4j.domain.dept.RestoreSysDeptByIdDomainService;
import com.ddd4j.domain.dept.SysDeptDomainRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RestoreSysDeptByIdDomainServiceImpl implements RestoreSysDeptByIdDomainService {

    private final SysDeptDomainRepository sysDeptDomainRepository;

    @Override
    public Mono<Void> restoreByIds(List<Long> ids) {
        return Flux.fromIterable(ids)
                .flatMap(id -> sysDeptDomainRepository.load(new DeptId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return sysDeptDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then();
    }
}
