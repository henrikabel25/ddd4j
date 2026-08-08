package com.ddd4j.application.service.user;

import com.ddd4j.application.service.user.dto.SysUserPostCommand;
import com.ddd4j.domain.user.*;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserPostRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysUserPostCommandService {

    private final SysUserPostDomainRepository sysUserPostDomainRepository;

    private final SysUserPostRepository sysUserPostRepository;

    private final SysUserPostDomainFactory sysUserPostDomainFactory;

    private final WipeSysUserPostByIdsDomainService wipeSysUserPostByIdsDomainService;

    private final DeleteSysUserPostByIdsDomainService deleteSysUserPostByIdsDomainService;

    private final RestoreSysUserPostByIdsDomainService restoreSysUserPostByIdsDomainService;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    @Transactional(rollbackFor = Exception.class)
    public Mono<Void> batchSave(Long userId, List<Long> postIds) {
        return sysUserPostRepository.deleteByUserId(userId)
                .thenMany(Flux.fromIterable(postIds))
                .flatMap(postId -> {
                    UserPostInfo info = new UserPostInfo(userId, postId);
                    SysUserPostDomain domain = sysUserPostDomainFactory.newInstance(info);
                    domain.create();
                    return sysUserPostDomainRepository.save(domain);
                })
                .then(invalidateSubjectLinkCaches());
    }

    /**
     * 岗位关联变更后失效相关缓存：列级/行级范围解析缓存（post 维度主体匹配依赖任职岗位）。
     */
    private Mono<Void> invalidateSubjectLinkCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty()));
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysUserPostByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysUserPostByIdsDomainService.wipeByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysUserPostByIdsDomainService.restoreByIds(ids);
    }
}
