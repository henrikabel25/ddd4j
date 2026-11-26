package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

public interface SysRoleRepository extends ReactiveCrudRepository<SysRoleEntity, Long> {

    Mono<SysRoleEntity> findByRoleCodeAndDeleteStatusFalse(String roleCode);

    /**
     * SELECT … FOR UPDATE on the role row: the saveByRole critical section, issued as the
     * first statement, so concurrent full saves of one role serialise.
     */
    @Query("SELECT id FROM sys_role WHERE id = :roleId FOR UPDATE")
    Mono<Long> lockByIdForUpdate(Long roleId);

    Mono<Long> countByOwnerStatusTrueAndDeleteStatusFalse();

    Flux<SysRoleEntity> findByOwnerStatusTrueAndDeleteStatusFalse();

    Mono<Long> countByIdInAndOwnerStatusTrueAndDeleteStatusFalse(List<Long> ids);
}
