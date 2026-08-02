package com.ddd4j.application.service.dict;

import com.ddd4j.domain.dict.WipeSysDictItemByIdsDomainService;
import com.ddd4j.infrastructure.persistence.r2dbc.SysDictItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

@Component
@RequiredArgsConstructor
public class WipeSysDictItemByIdsDomainServiceImpl implements WipeSysDictItemByIdsDomainService {

    private final SysDictItemRepository sysDictItemRepository;

    @Override
    public Mono<Void> deleteByIds(List<Long> ids) {
        return sysDictItemRepository.deleteAllById(ids);
    }
}
