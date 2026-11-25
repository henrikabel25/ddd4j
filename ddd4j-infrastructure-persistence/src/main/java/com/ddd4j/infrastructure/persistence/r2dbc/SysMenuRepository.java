package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;

public interface SysMenuRepository extends ReactiveCrudRepository<SysMenuEntity, Long> {

    /**
     * Find direct children of a parent menu filtered by delete_status.
     */
    Flux<SysMenuEntity> findByParentIdAndDeleteStatus(Long parentId, boolean deleteStatus);

    /**
     * Find direct children of a parent menu regardless of delete_status.
     */
    Flux<SysMenuEntity> findByParentId(Long parentId);

    /**
     * Find active root-level menus (no parent).
     */
    Flux<SysMenuEntity> findByDeleteStatusAndParentIdIsNull(boolean deleteStatus);

    /**
     * Find all menus by delete_status up to a given depth.
     */
    Flux<SysMenuEntity> findByDeleteStatusAndDepthLessThanEqual(boolean deleteStatus, int maxDepth);

    /**
     * Find menus by api address.
     */
    Flux<SysMenuEntity> findByApi(String api);

    /**
     * Find menus by id set.
     */
    Flux<SysMenuEntity> findByIdIn(Collection<Long> ids);

    /**
     * Find menus by id set and delete_status.
     */
    Flux<SysMenuEntity> findByIdInAndDeleteStatus(Collection<Long> ids, boolean deleteStatus);

    /**
     * Find menus by component path (D21② 反查入口：页面路径 → menuId).
     */
    Mono<SysMenuEntity> findByComponentAndMenuTypeAndDeleteStatus(String component, int menuType, boolean deleteStatus);

    /**
     * 行锁读取菜单行（SELECT ... FOR UPDATE）：saveByMenu 乐观锁的互斥段入口，
     * 同事务内首个语句执行，串行化同一按钮的并发全量保存。
     */
    @Query("SELECT id FROM sys_menu WHERE id = :menuId FOR UPDATE")
    Mono<Long> lockByIdForUpdate(Long menuId);
}
