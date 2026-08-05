package com.ddd4j.application.service.post;

import com.ddd4j.application.service.permissionColumn.PermissionColumnRuleCommandService;
import com.ddd4j.application.service.post.dto.SysPostView;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.post.DeleteSysPostByIdsDomainService;
import com.ddd4j.domain.post.PostId;
import com.ddd4j.domain.post.SysPostDomainRepository;
import com.ddd4j.domain.util.ReactiveTreeUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class DeleteSysPostByIdsDomainServiceImpl implements DeleteSysPostByIdsDomainService {

    private final SysPostDomainRepository sysPostDomainRepository;

    private final SysPostQueryService sysPostQueryService;

    private final PermissionColumnRuleCommandService permissionColumnRuleCommandService;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return sysPostQueryService.queryAllPost()
                .flatMap(ds -> Flux.fromIterable(ids)
                        .flatMap(id -> {
                            List<SysPostView> allChildren = ReactiveTreeUtils.findAllChildrenFrom(id, ds, SysPostView::getId, SysPostView::getParentId);
                            return Flux.fromIterable(allChildren).map(SysPostView::getId);
                        }).distinct().collectList())
                .flatMap(allIds -> Flux.fromIterable(allIds)
                        .flatMap(id -> sysPostDomainRepository.load(new PostId(id)).flatMap(domain -> {
                            domain.delete();
                            return sysPostDomainRepository.save(domain);
                        }), ReactiveSecurityUtils.concurrency()).then()
                        .then(permissionColumnRuleCommandService.cascadeRemovePostIds(allIds)));
    }
}
