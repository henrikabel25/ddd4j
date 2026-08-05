package com.ddd4j.application.service.post;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.application.service.post.dto.SysPostView;
import com.ddd4j.domain.post.WipeSysPostByIdsDomainService;
import com.ddd4j.domain.util.ReactiveTreeUtils;
import com.ddd4j.infrastructure.persistence.r2dbc.SysPostRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeSysPostByIdsDomainServiceImpl implements WipeSysPostByIdsDomainService {

    private final SysPostRepository sysPostRepository;

    private final SysPostQueryService sysPostQueryService;

    private final PermissionColumnRuleCommandService permissionColumnRuleCommandService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> wipeByIds(List<Long> ids) {
        return sysPostQueryService.queryAllPost()
                .flatMap(ds -> Flux.fromIterable(ids)
                        .flatMap(id -> {
                            List<SysPostView> allChildren = ReactiveTreeUtils.findAllChildrenFrom(id, ds, SysPostView::getId, SysPostView::getParentId);
                            return Flux.fromIterable(allChildren)
                                    .map(SysPostView::getId);
                        }).distinct().collectList())
                .flatMap(allIds -> Flux.fromIterable(allIds)
                        .flatMap(sysPostRepository::deleteById).then()
                        .then(permissionColumnRuleCommandService.cascadeRemovePostIds(allIds)));
    }
}
