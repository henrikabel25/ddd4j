package com.ddd4j.application.service.dept;

import com.ddd4j.application.service.dept.dto.SysDeptView;
import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleApplicationService;
import com.ddd4j.domain.dept.WipeSysDeptByIdsDomainService;
import com.ddd4j.domain.util.ReactiveTreeUtils;
import com.ddd4j.infrastructure.persistence.r2dbc.SysDeptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeSysDeptByIdsDomainServiceImpl implements WipeSysDeptByIdsDomainService {

    private final SysDeptRepository sysDeptRepository;

    private final SysDeptQueryService sysDeptQueryService;

    private final PermissionColumnRuleApplicationService permissionColumnRuleApplicationService;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return sysDeptQueryService.queryAllDept()
                .flatMap(ds -> Flux.fromIterable(ids)
                        .flatMap(id -> {
                            List<SysDeptView> allChildren = ReactiveTreeUtils.findAllChildrenFrom(id, ds, SysDeptView::getId, SysDeptView::getParentId);
                            return Flux.fromIterable(allChildren)
                                    .map(SysDeptView::getId);
                        }).distinct().collectList())
                .flatMap(allIds -> Flux.fromIterable(allIds)
                        .flatMap(sysDeptRepository::deleteById).then()
                        .then(permissionColumnRuleApplicationService.cascadeRemoveDeptIds(allIds)));
    }
}
