package com.ddd4j.application.service.dept;

import com.ddd4j.application.service.dept.dto.SysDeptView;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.dept.DeleteSysDeptByIdDomainService;
import com.ddd4j.domain.dept.DeptId;
import com.ddd4j.domain.dept.SysDeptDomainRepository;
import com.ddd4j.domain.util.ReactiveTreeUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class DeleteSysDeptByIdDomainServiceImpl implements DeleteSysDeptByIdDomainService {

    private final SysDeptDomainRepository sysDeptDomainRepository;

    private final SysDeptQueryService sysDeptQueryService;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return sysDeptQueryService.queryAllDept()
                .flatMapMany(ds -> Flux.fromIterable(ids)
                        .flatMap(id -> {
                            List<SysDeptView> allChildren = ReactiveTreeUtils.findAllChildrenFrom(id, ds, SysDeptView::getId, SysDeptView::getParentId);
                            return Flux.fromIterable(allChildren).map(SysDeptView::getId);
                        }).distinct()).flatMap(id -> sysDeptDomainRepository.load(new DeptId(id)).flatMap(domain -> {
                    domain.delete();
                    return sysDeptDomainRepository.save(domain);
                }), ReactiveSecurityUtils.concurrency()).then();
    }
}
