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
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.security.crypto.password.PasswordEncoder;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SysUserApplicationServiceKeyMissingTest {

    @Test
    void missingLocatorKeySurfacesAsBusinessErrorBeforeLoadingAggregate() {
        SysUserDomainRepository repository = Mockito.mock(SysUserDomainRepository.class);
        ColumnScopeWriteGuard guard = Mockito.mock(ColumnScopeWriteGuard.class);
        Mockito.when(guard.requireUpdateKey(ArgumentMatchers.eq(SysUserCommand.class), ArgumentMatchers.any()))
                .thenReturn(Mono.error(new PermissionColumnKeyMissingException()));
        SysUserApplicationService service = new SysUserApplicationService(repository,
                Mockito.mock(SysUserDomainFactory.class),
                Mockito.mock(WipeSysUserByIdsDomainService.class),
                Mockito.mock(PasswordEncoder.class),
                Mockito.mock(DeleteSysUserByIdDomainService.class),
                Mockito.mock(RestoreSysUserByIdDomainService.class),
                guard,
                Mockito.mock(ReactiveRedisCacheHelper.class));
        SysUserCommand command = new SysUserCommand();
        command.setUsername("nobody");

        StepVerifier.create(service.updateUser(command))
                .expectErrorSatisfies(error -> assertEquals(1978,
                        ((PermissionColumnKeyMissingException) error).getCode()))
                .verify();

        Mockito.verify(repository, Mockito.never()).load(ArgumentMatchers.<UserId>any());
    }
}
