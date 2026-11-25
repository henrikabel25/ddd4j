package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

import reactor.core.publisher.Mono;

import java.util.List;

public interface SysUserRepository extends ReactiveCrudRepository<SysUserEntity, Long> {

    /**
     * 统计指定用户 id 列表中启用的用户数量（lock_status=false 且 delete_status=false）。
     */
    Mono<Long> countByLockStatusFalseAndDeleteStatusFalseAndIdIn(List<Long> userIds);
}
