package com.ddd4j.application.service.gen;

import com.ddd4j.application.service.gen.dto.GenProjectInfoCommand;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.domain.gen.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GenProjectInfoCommandService {

    private final GenProjectInfoDomainRepository genProjectInfoDomainRepository;

    private final GenProjectInfoDomainFactory genProjectInfoDomainFactory;

    private final WipeGenProjectInfoByIdsDomainService wipeGenInfoByIdsDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    public Mono<Long> create(GenProjectInfoCommand command) {
        return create(command, null, null);
    }

    public Mono<Long> create(GenProjectInfoCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.guardCreate(GenProjectInfoCommand.class, command)
                .then(Mono.defer(() -> {
                    ProjectInfo projectInfo = new ProjectInfo(command.getTableName(), command.getPackageName(), command.getClassName(), command.getModuleName(), command.getProjectName());
                    GenProjectInfoExtendInfo extendInfo = new GenProjectInfoExtendInfo(command.getRequestName());
                    GenProjectInfoDomain genInfoDomain = genProjectInfoDomainFactory.newInstance(projectInfo, extendInfo);
                    genInfoDomain.create();
                    return genProjectInfoDomainRepository.save(genInfoDomain);
                }));
    }

    public Mono<Void> update(GenProjectInfoCommand command) {
        return update(command, null, null);
    }

    public Mono<Void> update(GenProjectInfoCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.requireUpdateKey(GenProjectInfoCommand.class, command)
                .then(Mono.defer(() -> genProjectInfoDomainRepository.load(new InfoId(command.getId()))))
                .flatMap(domain -> columnScopeWriteGuard.guardUpdate(GenProjectInfoCommand.class, command, domain)
                        .then(Mono.defer(() -> {
                            ProjectInfo projectInfo = new ProjectInfo(command.getTableName(), command.getPackageName(), command.getClassName(), command.getModuleName(), command.getProjectName());
                            GenProjectInfoExtendInfo extendInfo = new GenProjectInfoExtendInfo(command.getRequestName());
                            domain.update(projectInfo, extendInfo);
                            return genProjectInfoDomainRepository.save(domain);
                        }))).then();
    }

    public Mono<Void> delete(GenProjectInfoCommand command) {
        return genProjectInfoDomainRepository.load(new InfoId(command.getId())).flatMap(domain -> {
            domain.delete();
            return genProjectInfoDomainRepository.save(domain);
        }).then();
    }

    public Mono<Void> wipeByIds(List<Long> ids) {
        return wipeGenInfoByIdsDomainService.wipeByIds(ids);
    }
}
