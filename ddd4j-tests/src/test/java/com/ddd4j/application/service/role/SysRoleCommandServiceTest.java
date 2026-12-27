package com.ddd4j.application.service.role;

import com.ddd4j.application.service.permissionColumn.ColumnScopeWriteGuard;
import com.ddd4j.application.service.role.dto.SysRoleCommand;
import com.ddd4j.domain.role.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SysRoleApplicationServiceTest {

    private SysRoleDomainRepository sysRoleDomainRepository;
    private SysRoleDomainFactory sysRoleDomainFactory;
    private WipeSysRoleByIdsDomainService wipeSysRoleByIdsDomainService;
    private DeleteSysRoleByIdDomainService deleteSysRoleByIdDomainService;
    private RestoreSysRoleByIdDomainService restoreSysRoleByIdDomainService;
    private ColumnScopeWriteGuard columnScopeWriteGuard;

    private SysRoleApplicationService service;

    @SuppressWarnings("unchecked")
    private static Answer<Object> defaultAnswer() {
        return (InvocationOnMock invocation) -> {
            Class<?> returnType = invocation.getMethod().getReturnType();
            if (returnType == Mono.class) {
                return Mono.empty();
            }
            return Mockito.RETURNS_DEEP_STUBS.answer(invocation);
        };
    }

    @BeforeEach
    void setUp() {
        sysRoleDomainRepository = mock(SysRoleDomainRepository.class, defaultAnswer());
        sysRoleDomainFactory = mock(SysRoleDomainFactory.class, defaultAnswer());
        wipeSysRoleByIdsDomainService = mock(WipeSysRoleByIdsDomainService.class, defaultAnswer());
        deleteSysRoleByIdDomainService = mock(DeleteSysRoleByIdDomainService.class, defaultAnswer());
        restoreSysRoleByIdDomainService = mock(RestoreSysRoleByIdDomainService.class, defaultAnswer());
        columnScopeWriteGuard = mock(ColumnScopeWriteGuard.class, defaultAnswer());
        service = new SysRoleApplicationService(sysRoleDomainRepository, sysRoleDomainFactory,
                wipeSysRoleByIdsDomainService, deleteSysRoleByIdDomainService,
                restoreSysRoleByIdDomainService, columnScopeWriteGuard);
    }

    @Test
    @DisplayName("createRole 应设置 ownerStatus=false")
    void createRoleShouldSetOwnerStatusFalse() {
        SysRoleCommand command = new SysRoleCommand();
        command.setId(1L);
        command.setRoleName("test");
        command.setRoleCode("TEST");
        command.setRoleDesc("desc");
        command.setRoleStatus(true);
        command.setDeptId(100L);

        SysRoleDomain domain = new SysRoleDomain();
        when(sysRoleDomainFactory.newInstance(any(RoleId.class), any(RoleBasicInfo.class), any(RoleExtendInfo.class), any()))
                .thenReturn(domain);
        when(sysRoleDomainRepository.save(domain)).thenReturn(Mono.just(1L));

        StepVerifier.create(service.createRole(command))
                .expectNext(1L)
                .verifyComplete();

        ArgumentCaptor<RoleBasicInfo> basicInfoCaptor = ArgumentCaptor.forClass(RoleBasicInfo.class);
        verify(sysRoleDomainFactory).newInstance(any(RoleId.class), basicInfoCaptor.capture(), any(RoleExtendInfo.class), any());
        assertEquals(false, basicInfoCaptor.getValue().roleOwner());
    }

    @Test
    @DisplayName("updateRole 应保留现有 ownerStatus")
    void updateRoleShouldPreserveExistingOwnerStatus() {
        SysRoleCommand command = new SysRoleCommand();
        command.setId(1L);
        command.setRoleName("updated");
        command.setRoleCode("UPD");
        command.setRoleDesc("desc");
        command.setRoleStatus(true);
        command.setDeptId(100L);

        RoleBasicInfo existingBasicInfo = new RoleBasicInfo("old", "OLD", true);
        SysRoleDomain domain = new SysRoleDomain();
        domain.setRoleId(new RoleId(1L));
        domain.setRoleBasicInfo(existingBasicInfo);
        domain.setRoleExtendInfo(new RoleExtendInfo("old desc", true));

        when(sysRoleDomainRepository.load(new RoleId(1L))).thenReturn(Mono.just(domain));
        when(sysRoleDomainRepository.save(any(SysRoleDomain.class))).thenReturn(Mono.just(1L));

        StepVerifier.create(service.updateRole(command))
                .verifyComplete();

        assertEquals(true, domain.getRoleBasicInfo().roleOwner());
    }

    @Test
    @DisplayName("deleteRole 应委托给 domain service")
    void deleteRoleShouldDelegateToDomainService() {
        when(deleteSysRoleByIdDomainService.deleteByIds(List.of(1L))).thenReturn(Mono.empty());

        StepVerifier.create(service.deleteRole(List.of(1L)))
                .verifyComplete();
        verify(deleteSysRoleByIdDomainService).deleteByIds(List.of(1L));
    }

    @Test
    @DisplayName("wipe 应委托给 domain service")
    void wipeShouldDelegateToDomainService() {
        when(wipeSysRoleByIdsDomainService.deleteByIds(List.of(1L))).thenReturn(Mono.empty());

        StepVerifier.create(service.wipe(List.of(1L)))
                .verifyComplete();
        verify(wipeSysRoleByIdsDomainService).deleteByIds(List.of(1L));
    }

    @Test
    @DisplayName("restore 应委托给 domain service")
    void restoreShouldDelegateToDomainService() {
        when(restoreSysRoleByIdDomainService.restoreByIds(List.of(1L))).thenReturn(Mono.empty());

        StepVerifier.create(service.restore(List.of(1L)))
                .verifyComplete();
        verify(restoreSysRoleByIdDomainService).restoreByIds(List.of(1L));
    }
}
