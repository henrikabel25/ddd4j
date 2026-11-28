package com.ddd4j.application.service.user;

import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.user.dto.SysUserCommand;
import com.ddd4j.domain.user.*;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysUserCommandService {

    private final SysUserDomainRepository sysUserDomainRepository;

    private final SysUserDomainFactory sysUserDomainFactory;

    private final WipeSysUserByIdsDomainService wipeSysUserByIdsDomainService;

    private final PasswordEncoder passwordEncoder;

    private final DeleteSysUserByIdDomainService deleteSysUserByIdDomainService;

    private final RestoreSysUserByIdDomainService restoreSysUserByIdDomainService;

    private final ColumnScopeWriteGuard columnScopeWriteGuard;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    public Mono<Long> createUser(SysUserCommand command) {
        return createUser(command, null, null);
    }

    public Mono<Long> createUser(SysUserCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.guardCreate(SysUserCommand.class, command)
                .then(Mono.defer(() -> {
                    Account account = new Account();
                    account.setUsername(new Username(command.getUsername()));
                    account.setPassword(new Password(passwordEncoder.encode(command.getPassword())));
                    account.setPhone(command.getPhone());
                    account.setEmail(command.getEmail());
                    account.setLockStatus(command.getLockStatus());

                    ExtendInfo extendInfo = new ExtendInfo();
                    extendInfo.setAvatar(command.getAvatar());
                    extendInfo.setSex(command.getSex());

                    SysUserDomain sysUserDomain = sysUserDomainFactory.newInstance(account, extendInfo, command.getDeptId());
                    sysUserDomain.create();

                    return sysUserDomainRepository.save(sysUserDomain);
                }));
    }

    public Mono<Void> updateUser(SysUserCommand command) {
        return updateUser(command, null, null);
    }

    public Mono<Void> updateUser(SysUserCommand command, Long menuId, String apiPath) {
        return columnScopeWriteGuard.requireUpdateKey(SysUserCommand.class, command)
                .then(Mono.defer(() -> sysUserDomainRepository.load(new UserId(command.getId()))))
                .flatMap(domain -> columnScopeWriteGuard.guardUpdate(SysUserCommand.class, command, domain)
                        .then(Mono.defer(() -> {
                            Account account = new Account();
                            account.setUsername(new Username(command.getUsername()));
                            // 密码：仅在提交了新的原始密码（白名单内且非空、非旧哈希）时重新编码；
                            // 未提交/未变更/被列权限旧值回填时原样保留旧哈希，绝不再 encode（修复双重编码）。
                            String oldHash = domain.getAccount().getPassword().value();
                            String submitted = command.getPassword();
                            account.setPassword(submitted == null || submitted.isBlank() || submitted.equals(oldHash)
                                    ? new Password(oldHash)
                                    : new Password(passwordEncoder.encode(submitted)));
                            account.setEmail(command.getEmail());
                            account.setPhone(command.getPhone());
                            account.setLockStatus(command.getLockStatus());

                            ExtendInfo extendInfo = new ExtendInfo();
                            extendInfo.setAvatar(command.getAvatar());
                            extendInfo.setSex(command.getSex());

                            domain.updateUser(account, extendInfo, command.getDeptId());
                            return sysUserDomainRepository.save(domain);
                        }))).then(Mono.defer(this::invalidateScopeCaches));
    }

    // user attribution (dept) feeds column/row scope cache resolution
    private Mono<Void> invalidateScopeCaches() {
        return reactiveRedisCacheHelper.deleteCache("col:scope:*").onErrorResume(e -> Mono.empty())
                .then(reactiveRedisCacheHelper.deleteCache("row:scope:*").onErrorResume(e -> Mono.empty()));
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeSysUserByIdsDomainService.deleteByIds(ids);
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteSysUserByIdDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreSysUserByIdDomainService.restoreByIds(ids);
    }
}
