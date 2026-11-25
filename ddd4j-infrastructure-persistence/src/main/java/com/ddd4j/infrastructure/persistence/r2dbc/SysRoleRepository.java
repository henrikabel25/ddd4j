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
     * 行锁读取角色行（SELECT ... FOR UPDATE）：saveByRole 乐观锁的互斥段入口，
     * 同事务内首个语句执行，串行化同一角色的并发全量保存。
     */
    @Query("SELECT id FROM sys_role WHERE id = :roleId FOR UPDATE")
    Mono<Long> lockByIdForUpdate(Long roleId);

    /**
     * 统计活跃的 owner 角色数量（owner_status=true 且 delete_status=false）。
     */
    Mono<Long> countByOwnerStatusTrueAndDeleteStatusFalse();

    /**
     * 查找所有活跃的 owner 角色。
     */
    Flux<SysRoleEntity> findByOwnerStatusTrueAndDeleteStatusFalse();

    /**
     * 统计指定 id 列表中活跃的 owner 角色数量。
     */
    Mono<Long> countByIdInAndOwnerStatusTrueAndDeleteStatusFalse(List<Long> ids);
}
