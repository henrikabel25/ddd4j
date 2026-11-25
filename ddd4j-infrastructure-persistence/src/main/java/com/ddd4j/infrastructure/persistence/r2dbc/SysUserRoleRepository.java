package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;

import reactor.core.publisher.Flux;

import java.util.List;

public interface SysUserRoleRepository extends ReactiveCrudRepository<SysUserRoleEntity, Long> {

    /**
     * 查找指定角色 id 列表中的所有活跃用户角色关联。
     */
    Flux<SysUserRoleEntity> findByRoleIdInAndDeleteStatusFalse(List<Long> roleIds);

    /**
     * 查找指定用户的所有活跃角色关联。
     */
    Flux<SysUserRoleEntity> findByUserIdAndDeleteStatusFalse(Long userId);
}
