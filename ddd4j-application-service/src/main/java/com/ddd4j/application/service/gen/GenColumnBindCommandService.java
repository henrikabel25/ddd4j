package com.ddd4j.application.service.gen;

import com.ddd4j.application.service.gen.dto.GenColumnBindCommand;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.domain.gen.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GenColumnBindCommandService {

    private final GenColumnBindDomainRepository genColumnBindDomainRepository;

    private final GenColumnBindDomainFactory genColumnBindDomainFactory;

    private final WipeGenColumnBindByIdsDomainService wipeGenColumnBindByIdsDomainService;

    private final DeleteGenColumnBindDomainService deleteGenColumnBindDomainService;

    private final RestoreGenColumnBindDomainService restoreGenColumnBindDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    public Mono<Long> create(GenColumnBindCommand command) {
        return create(command, null, null);
    }

    public Mono<Long> create(GenColumnBindCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.guardCreate(GenColumnBindCommand.class, command)
                .then(Mono.defer(() -> {
                    GenColumnBindBasicInfo basicInfo = new GenColumnBindBasicInfo(command.getColumnType(), command.getEntityType(), command.getComponentType(), command.getTypescriptType());
                    GenColumnBindDomain genColumnBindDomain = genColumnBindDomainFactory.newInstance(basicInfo);
                    genColumnBindDomain.create();
                    return genColumnBindDomainRepository.save(genColumnBindDomain);
                }));
    }

    public Mono<Void> update(GenColumnBindCommand command) {
        return update(command, null, null);
    }

    public Mono<Void> update(GenColumnBindCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.requireUpdateKey(GenColumnBindCommand.class, command)
                .then(Mono.defer(() -> genColumnBindDomainRepository.load(new ColumnBindId(command.getId()))))
                .flatMap(domain -> columnScopeWriteGuard.guardUpdate(GenColumnBindCommand.class, command, domain)
                        .then(Mono.defer(() -> {
                            GenColumnBindBasicInfo basicInfo = new GenColumnBindBasicInfo(command.getColumnType(), command.getEntityType(), command.getComponentType(), command.getTypescriptType());
                            domain.update(basicInfo);
                            return genColumnBindDomainRepository.save(domain);
                        }))).then();
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteGenColumnBindDomainService.deleteByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeGenColumnBindByIdsDomainService.wipeByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreGenColumnBindDomainService.restoreByIds(ids);
    }
}
