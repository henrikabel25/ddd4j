package com.springddd.infrastructure.persistence.r2dbc;

import com.springddd.infrastructure.persistence.entity.SysRoleEntity;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

import reactor.core.publisher.Mono;

public interface SysRoleRepository extends ReactiveCrudRepository<SysRoleEntity, Long> {

    Mono<SysRoleEntity> findByRoleCodeAndDeleteStatusFalse(String roleCode);

    /**
     * 行锁读取角色行（SELECT ... FOR UPDATE）：saveByRole 乐观锁的互斥段入口，
     * 同事务内首个语句执行，串行化同一角色的并发全量保存。
     */
    @Query("SELECT id FROM sys_role WHERE id = :roleId FOR UPDATE")
    Mono<Long> lockByIdForUpdate(Long roleId);
}
