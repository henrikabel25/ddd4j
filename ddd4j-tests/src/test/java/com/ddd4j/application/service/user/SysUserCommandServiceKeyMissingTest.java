package com.ddd4j.application.service.user;

import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.user.dto.SysUserCommand;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnKeyMissingException;
import com.ddd4j.domain.user.DeleteSysUserByIdDomainService;
import com.ddd4j.domain.user.RestoreSysUserByIdDomainService;
import com.ddd4j.domain.user.SysUserDomainFactory;
import com.ddd4j.domain.user.SysUserDomainRepository;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.domain.user.WipeSysUserByIdsDomainService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.security.crypto.password.PasswordEncoder;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 钉住 F5 的一条真机踩过的顺序：<b>1978 必须赶在 {@code repository.load(new UserId(id))} 之前判</b>。
 * <p>id 值对象自己会拒 null（"Id must not be null" → 走成 500 黑话），而 {@code load(...)} 是普通方法调用、
 * 在装配阶段就会执行——不套 {@code Mono.defer} 的话业务链拿到的是 500 而不是 1978
 * （命令行验收 {@code evidence/f5-accept.py} 第 4 组当场红过一次）。
 */
class SysUserCommandServiceKeyMissingTest {

    @Test
    void missingLocatorKeySurfacesAsBusinessErrorBeforeLoadingAggregate() {
        SysUserDomainRepository repository = Mockito.mock(SysUserDomainRepository.class);
        ColumnScopeWriteGuard guard = Mockito.mock(ColumnScopeWriteGuard.class);
        Mockito.when(guard.requireUpdateKey(ArgumentMatchers.eq(SysUserCommand.class), ArgumentMatchers.any()))
                .thenReturn(Mono.error(new PermissionColumnKeyMissingException()));
        SysUserCommandService service = new SysUserCommandService(repository,
                Mockito.mock(SysUserDomainFactory.class),
                Mockito.mock(WipeSysUserByIdsDomainService.class),
                Mockito.mock(PasswordEncoder.class),
                Mockito.mock(DeleteSysUserByIdDomainService.class),
                Mockito.mock(RestoreSysUserByIdDomainService.class),
                guard);
        SysUserCommand command = new SysUserCommand();
        command.setUsername("nobody");

        StepVerifier.create(service.updateUser(command))
                .expectErrorSatisfies(error -> assertEquals(1978,
                        ((PermissionColumnKeyMissingException) error).getCode()))
                .verify();

        Mockito.verify(repository, Mockito.never()).load(ArgumentMatchers.<UserId>any());
    }
}
