package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

import java.util.List;

public interface PermissionColumnRuleRepository extends ReactiveCrudRepository<PermissionColumnRuleEntity, Long> {

    Flux<PermissionColumnRuleEntity> findByMenuIdAndDeleteStatus(Long menuId, Boolean deleteStatus);

    /**
     * 按数据类取规则行（C-1 坐标的前两段）：动作在应用层分桶，一条 SQL 拿全三份清单，
     * 免得三个动作各查一次、三份口径各算各的。走索引 {@code idx_permission_column_target}。
     * <p>老的那个 {@code findByMenuIdAndEntityGroupAndDeleteStatus} 已删：坐标不再含页面与实体组，
     * 且 {@code entity_group} 在本库里<b>从来没有这一列</b>、实体上已 {@code @Transient} ——
     * Spring Data 的派生查询引用 transient 属性会在首次调用时抛 {@code RepositoryException}，
     * 也就是说配置台的保存路径此前在本库根本跑不通（详见 05-进度.md 序号 5）。
     */
    Flux<PermissionColumnRuleEntity> findByTargetClassAndDeleteStatus(String targetClass, Boolean deleteStatus);

    /**
     * 保存前的行锁：把本次要替换的 (数据类, 动作) 那批行锁住，锁内重算版本戳再比对（D15 的乐观锁口径不变，
     * 换的只是"锁哪一批行"）。
     * <p>不再锁 {@code sys_menu} 页面行 —— 新坐标下规则不挂在任何菜单行上，页面行锁不住并发的同组提交。
     * 该 (数据类, 动作) 一行都没有时，InnoDB 在 {@code idx_permission_column_target} 上加区间锁，
     * 所以"首次保存"与"同时首次保存"也是串起来的。
     */
    @Query("select id from permission_column where target_class = :targetClass and action = :action"
            + " and delete_status = 0 for update")
    Flux<Long> lockIdsByTargetClassAndAction(String targetClass, String action);

    Flux<PermissionColumnRuleEntity> findByMenuIdIn(List<Long> menuIds);

    Flux<PermissionColumnRuleEntity> findByMenuIdInAndDeleteStatus(List<Long> menuIds, Boolean deleteStatus);
}
