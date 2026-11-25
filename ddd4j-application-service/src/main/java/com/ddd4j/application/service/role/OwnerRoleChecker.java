package com.ddd4j.application.service.role;

import com.ddd4j.infrastructure.persistence.entity.SysUserRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Owner 角色检查器：判断指定用户是否拥有至少一个 owner 角色。
 *
 * <p>此组件仅供序号 10（按钮码双重校验）使用，序号 9 不应用到任何动作。
 */
@Component
@RequiredArgsConstructor
public class OwnerRoleChecker {

    private final SysUserRoleRepository sysUserRoleRepository;
    private final SysRoleRepository sysRoleRepository;

    /**
     * 检查指定用户是否拥有至少一个 owner 角色。
     *
     * @param userId 用户 id
     * @return Mono<Boolean> true 如果用户有 owner 角色，false 否则
     */
    public Mono<Boolean> hasOwnerRole(Long userId) {
        if (userId == null) {
            return Mono.just(false);
        }

        return sysUserRoleRepository.findByUserIdAndDeleteStatusFalse(userId)
                .map(SysUserRoleEntity::getRoleId)
                .distinct()
                .collectList()
                .flatMap(roleIds -> {
                    if (roleIds.isEmpty()) {
                        return Mono.just(false);
                    }
                    return sysRoleRepository.countByIdInAndOwnerStatusTrueAndDeleteStatusFalse(roleIds)
                            .map(count -> count > 0);
                });
    }
}
