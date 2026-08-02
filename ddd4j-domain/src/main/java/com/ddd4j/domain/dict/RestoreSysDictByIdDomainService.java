package com.ddd4j.domain.dict;

import reactor.core.publisher.Mono;

import java.util.List;

public interface RestoreSysDictByIdDomainService {

    Mono<Void> restoreByIds(List<Long> ids);
}
