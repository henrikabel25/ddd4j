package com.ddd4j.application.service.dict;

import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.dict.dto.SysDictItemCommand;
import com.ddd4j.domain.dict.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysDictItemCommandService {

    private final SysDictItemDomainRepository sysDictItemDomainRepository;

    private final SysDictItemDomainFactory sysDictItemDomainFactory;

    private final WipeSysDictItemByIdsDomainService wipeSysDictItemByIdsDomainService;

    private final DeleteSysDictItemByIdDomainService deleteSysDictItemByIdDomainService;

    private final RestoreSysDictItemByIdDomainService restoreSysDictItemByIdDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    public Mono<Long> create(SysDictItemCommand command) {
        return create(command, null, null);
    }

    public Mono<Long> create(SysDictItemCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.guardCreate(SysDictItemCommand.class, command)
                .then(Mono.defer(() -> {
                    DictItemBasicInfo basicInfo = new DictItemBasicInfo(command.getItemLabel(), command.getItemValue());
                    DictItemExtendInfo extendInfo = new DictItemExtendInfo(command.getSortOrder(), command.getItemStatus());

                    SysDictItemDomain domain = sysDictItemDomainFactory.newInstance(new DictId(command.getDictId()), basicInfo, extendInfo);
                    domain.create();

                    return sysDictItemDomainRepository.save(domain);
                }));
    }

    public Mono<Void> update(SysDictItemCommand command) {
        return update(command, null, null);
    }

    public Mono<Void> update(SysDictItemCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.requireUpdateKey(SysDictItemCommand.class, command)
                .then(Mono.defer(() -> sysDictItemDomainRepository.load(new DictItemId(command.getId()))))
                .flatMap(domain -> columnScopeWriteGuard.guardUpdate(SysDictItemCommand.class, command, domain)
                        .then(Mono.defer(() -> {
                            DictItemBasicInfo basicInfo = new DictItemBasicInfo(command.getItemLabel(), command.getItemValue());
                            DictItemExtendInfo extendInfo = new DictItemExtendInfo(command.getSortOrder(), command.getItemStatus());

                            domain.update(basicInfo, extendInfo);

                            return sysDictItemDomainRepository.save(domain);
                        }))).then();
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysDictItemByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysDictItemByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysDictItemByIdDomainService.restoreByIds(ids);
    }
}
