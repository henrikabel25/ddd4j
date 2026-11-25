package com.ddd4j.application.service.dict;

import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.dict.dto.SysDictCommand;
import com.ddd4j.domain.dict.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysDictCommandService {

    private final SysDictDomainRepository sysDictDomainRepository;

    private final SysDictDomainFactory sysDictDomainFactory;

    private final WipeSysDictByIdsDomainService wipeSysDictByIdsDomainService;

    private final DeleteSysDictByIdDomainService deleteSysDictByIdDomainService;

    private final RestoreSysDictByIdDomainService restoreSysDictByIdDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    public Mono<Long> create(SysDictCommand command) {
        return create(command, null, null);
    }

    public Mono<Long> create(SysDictCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.guardCreate(SysDictCommand.class, command)
                .then(Mono.defer(() -> {
                    DictBasicInfo basicInfo = new DictBasicInfo(command.getDictName(), command.getDictCode());
                    DictExtendInfo extendInfo = new DictExtendInfo(command.getSortOrder(), command.getDictStatus());
                    SysDictDomain sysDictDomain = sysDictDomainFactory.newInstance(basicInfo, extendInfo);
                    sysDictDomain.create();
                    return sysDictDomainRepository.save(sysDictDomain);
                }));
    }

    public Mono<Void> update(SysDictCommand command) {
        return update(command, null, null);
    }

    public Mono<Void> update(SysDictCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.requireUpdateKey(SysDictCommand.class, command)
                .then(Mono.defer(() -> sysDictDomainRepository.load(new DictId(command.getId()))))
                .flatMap(domain -> columnScopeWriteGuard.guardUpdate(SysDictCommand.class, command, domain)
                        .then(Mono.defer(() -> {
                            DictBasicInfo basicInfo = new DictBasicInfo(command.getDictName(), command.getDictCode());
                            DictExtendInfo extendInfo = new DictExtendInfo(command.getSortOrder(), command.getDictStatus());

                            domain.update(basicInfo, extendInfo);
                            return sysDictDomainRepository.save(domain);
                        }))).then();
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysDictByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysDictByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysDictByIdDomainService.restoreByIds(ids);
    }
}
