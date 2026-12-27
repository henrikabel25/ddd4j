package com.ddd4j.application.service.user;

import com.ddd4j.domain.user.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysUserRoleApplicationService {

    private final LinkUsersAndRolesDomainService linkUsersAndRolesDomainService;

    private final WipeSysUserRoleByIdsDomainService wipeSysUserRoleByIdsDomainService;

    public Mono<Void> create(Long userId, List<Long> roleIds) {
        return linkUsersAndRolesDomainService.link(userId, roleIds);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysUserRoleByIdsDomainService.deleteByIds(ids);
    }
}
