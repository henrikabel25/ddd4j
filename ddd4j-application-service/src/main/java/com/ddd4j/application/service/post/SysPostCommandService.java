package com.ddd4j.application.service.post;

import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.post.dto.SysPostCommand;
import com.ddd4j.domain.post.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysPostCommandService {

    private final SysPostDomainRepository sysPostDomainRepository;

    private final SysPostDomainFactory sysPostDomainFactory;

    private final WipeSysPostByIdsDomainService wipeSysPostByIdsDomainService;

    private final DeleteSysPostByIdsDomainService deleteSysPostByIdsDomainService;

    private final RestoreSysPostByIdsDomainService restoreSysPostByIdsDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    public Mono<Long> create(SysPostCommand command) {
        return create(command, null, null);
    }

    public Mono<Long> create(SysPostCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.guardCreate(SysPostCommand.class, command)
                .then(Mono.defer(() -> {
                    PostBasicInfo basicInfo = new PostBasicInfo(command.getPostCode(), command.getPostName());
                    PostExtendInfo extendInfo = new PostExtendInfo(command.getParentId(), command.getSortOrder(), command.getPostStatus());

                    SysPostDomain domain = sysPostDomainFactory.newInstance(basicInfo, extendInfo);
                    domain.create();

                    return sysPostDomainRepository.save(domain);
                }));
    }

    public Mono<Void> update(SysPostCommand command) {
        return update(command, null, null);
    }

    public Mono<Void> update(SysPostCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.requireUpdateKey(SysPostCommand.class, command)
                .then(Mono.defer(() -> sysPostDomainRepository.load(new PostId(command.getId()))))
                .flatMap(domain -> columnScopeWriteGuard.guardUpdate(SysPostCommand.class, command, domain)
                        .then(Mono.defer(() -> {
                            PostBasicInfo basicInfo = new PostBasicInfo(command.getPostCode(), command.getPostName());
                            PostExtendInfo extendInfo = new PostExtendInfo(command.getParentId(), command.getSortOrder(), command.getPostStatus());

                            domain.update(basicInfo, extendInfo);
                            return sysPostDomainRepository.save(domain);
                        }))).then();
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysPostByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysPostByIdsDomainService.wipeByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysPostByIdsDomainService.restoreByIds(ids);
    }
}
