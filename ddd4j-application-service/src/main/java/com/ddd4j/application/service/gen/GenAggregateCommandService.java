package com.ddd4j.application.service.gen;

import com.ddd4j.application.service.gen.dto.GenAggregateCommand;
import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.domain.gen.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GenAggregateCommandService {

    private final GenAggregateDomainRepository genAggregateDomainRepository;

    private final GenAggregateDomainFactory aggregateDomainFactory;

    private final WipeGenAggregateDomainService wipeGenAggregateDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    public Mono<Long> create(GenAggregateCommand command) {
        return create(command, null, null);
    }

    public Mono<Long> create(GenAggregateCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.guardCreate(GenAggregateCommand.class, command)
                .then(Mono.defer(() -> {
                    GenAggregateValueObject valueObject = new GenAggregateValueObject(command.getObjectName(), command.getObjectValue(), command.getObjectType());
                    GenAggregateExtendInfo extendInfo = new GenAggregateExtendInfo(command.getHasCreated());

                    GenAggregateDomain domain = aggregateDomainFactory.newInstance(new InfoId(command.getInfoId()), valueObject, extendInfo);
                    domain.create();
                    return genAggregateDomainRepository.save(domain);
                }));
    }

    public Mono<Void> update(GenAggregateCommand command) {
        return update(command, null, null);
    }

    public Mono<Void> update(GenAggregateCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.requireUpdateKey(GenAggregateCommand.class, command)
                .then(Mono.defer(() -> genAggregateDomainRepository.load(new AggregateId(command.getId()))))
                
                .flatMap(domain -> columnScopeWriteGuard.guardUpdate(GenAggregateCommand.class, command, domain)
                        .then(Mono.defer(() -> {
                            GenAggregateValueObject valueObject = new GenAggregateValueObject(command.getObjectName(), command.getObjectValue(), command.getObjectType());
                            GenAggregateExtendInfo extendInfo = new GenAggregateExtendInfo(command.getHasCreated());
                            domain.update(new InfoId(command.getInfoId()), valueObject, extendInfo);
                            return genAggregateDomainRepository.save(domain);
                        }))).then();
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeGenAggregateDomainService.wipe(ids);
    }

    public Mono<Void> delete(List<Long> ids) {
        return reactor.core.publisher.Flux.fromIterable(ids)
                .flatMap(id -> genAggregateDomainRepository.load(new AggregateId(id))
                        .flatMap(domain -> {
                            domain.delete();
                            return genAggregateDomainRepository.save(domain);
                        }), com.ddd4j.domain.auth.ReactiveSecurityUtils.concurrency())
                .then();
    }

    public Mono<Void> restore(List<Long> ids) {
        return reactor.core.publisher.Flux.fromIterable(ids)
                .flatMap(id -> genAggregateDomainRepository.load(new AggregateId(id))
                        .flatMap(domain -> {
                            domain.restore();
                            return genAggregateDomainRepository.save(domain);
                        }), com.ddd4j.domain.auth.ReactiveSecurityUtils.concurrency())
                .then();
    }
}
