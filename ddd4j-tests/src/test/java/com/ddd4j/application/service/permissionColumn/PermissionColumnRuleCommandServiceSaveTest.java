package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.dto.SaveMenuRulesCommand;
import com.ddd4j.domain.permissionColumn.DeletePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleBasicInfo;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomain;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainFactory;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleDomainRepository;
import com.ddd4j.domain.permissionColumn.PermissionColumnRuleId;
import com.ddd4j.domain.permissionColumn.RestorePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.WipePermissionColumnRuleDomainService;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnActionInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnExcludedFieldUnknownException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRequiredFieldMissingException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnRuleDuplicateException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnSubjectRequiredException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnTargetClassInvalidException;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnVersionConflictException;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.menu.exception.MenuPermissionDeniedException;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PermissionColumnRuleApplicationServiceSaveTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final RuleSubjectFingerprint fingerprint = new RuleSubjectFingerprint(objectMapper);

    private PermissionColumnRuleDomainRepository domainRepository;

    private PermissionColumnRuleDomainFactory factory;

    private WipePermissionColumnRuleDomainService wipeService;

    private PermissionColumnRuleRepository repository;

    private ScanBaseline scanBaseline;

    private ColumnConsoleScopeGuard consoleScopeGuard;

    private PermissionColumnRuleApplicationService service;

    @BeforeEach
    void wireMocks() {
        domainRepository = mock(PermissionColumnRuleDomainRepository.class);
        factory = mock(PermissionColumnRuleDomainFactory.class);
        wipeService = mock(WipePermissionColumnRuleDomainService.class);
        repository = mock(PermissionColumnRuleRepository.class);
        scanBaseline = mock(ScanBaseline.class);
        consoleScopeGuard = mock(ColumnConsoleScopeGuard.class);
        ReactiveRedisCacheHelper cacheHelper = mock(ReactiveRedisCacheHelper.class);
        OwnerRoleChecker ownerRoleChecker = mock(OwnerRoleChecker.class);
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(false));
        when(consoleScopeGuard.isOwner()).thenReturn(Mono.just(false));
        when(consoleScopeGuard.requireClassAccess(anyString())).thenReturn(Mono.empty());
        when(consoleScopeGuard.visibleFields(anyString()))
                .thenReturn(Mono.just(Set.of("id", "username", "phone", "nickname")));
        service = new PermissionColumnRuleApplicationService(domainRepository, factory,
                mock(DeletePermissionColumnRuleDomainService.class), mock(RestorePermissionColumnRuleDomainService.class),
                wipeService, repository, cacheHelper, scanBaseline, fingerprint, ownerRoleChecker,
                mock(ColumnInventoryScanner.class), consoleScopeGuard, objectMapper,
                mock(org.springframework.context.MessageSource.class));

        when(scanBaseline.knownClassNames()).thenReturn(Set.of(VIEW));
        when(scanBaseline.scanned(VIEW)).thenReturn(Optional.of(new ScannedClass(VIEW, ScannedClass.Source.VIEW,
                List.of("id", "username", "phone", "nickname"), Set.of("username"), Set.of("id"),
                Set.of("/sys/user"))));
        when(cacheHelper.deleteCache(anyString())).thenReturn(Mono.empty());
        when(repository.lockIdsByTargetClassAndAction(anyString(), anyString())).thenReturn(Flux.empty());
        when(repository.findByTargetClassAndDeleteStatus(anyString(), any())).thenReturn(Flux.empty());
        when(domainRepository.save(any())).thenReturn(Mono.just(1L));
        when(wipeService.wipeByIds(any())).thenReturn(Mono.empty());
        when(factory.newInstance(any())).thenAnswer(invocation -> freshDomain(invocation.getArgument(0)));
    }

    @Test
    void staleVersionShouldRejectWithoutAnyWrite() {
        PermissionColumnRuleEntity roleGroup = stored(11L, "READ", List.of(1L), List.of(), List.of("phone"), 3L);
        given(roleGroup);
        SaveMenuRulesCommand command = command("READ", roleGroup, List.of());
        command.setVersion("9:9:9:9");

        assertThrows(PermissionColumnVersionConflictException.class, () -> withSecurityContext(service.saveByMenu(null, command)));
        verify(domainRepository, never()).save(any());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void classOutsideScanBaselineShouldBeRejected() {
        SaveMenuRulesCommand command = payload("READ", List.of(1L), List.of(), List.of("phone"));
        command.setTargetClass("com.ddd4j.application.service.dept.dto.SysDeptView");

        assertEquals(1972, assertThrows(PermissionColumnTargetClassInvalidException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
        verify(domainRepository, never()).save(any());
    }

    @Test
    void unknownActionShouldBeRejectedBeforeAnyQuery() {
        SaveMenuRulesCommand command = payload("DELETE", List.of(1L), List.of(), List.of("phone"));

        assertEquals(1973, assertThrows(PermissionColumnActionInvalidException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
        verify(repository, never()).findByTargetClassAndDeleteStatus(anyString(), any());
    }

    @Test
    void fieldNotBelongingToTheClassShouldBeRejected() {
        SaveMenuRulesCommand command = payload("READ", List.of(1L), List.of(), List.of("salary"));

        assertEquals(1974, assertThrows(PermissionColumnExcludedFieldUnknownException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
        verify(domainRepository, never()).save(any());
    }

    @Test
    void requiredOrStructFieldShouldNeverBeExcludable() {
        SaveMenuRulesCommand command = payload("READ", List.of(1L), List.of(), List.of("username", "id"));

        assertEquals(1971, assertThrows(PermissionColumnRequiredFieldMissingException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
        verify(domainRepository, never()).save(any());
    }

    @Test
    void ruleWithoutAnySubjectShouldBeRejected() {
        SaveMenuRulesCommand command = payload("READ", List.of(), List.of(), List.of("phone"));

        assertEquals(1961, assertThrows(PermissionColumnSubjectRequiredException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
    }

    @Test
    void subjectCollidingWithAnotherGroupShouldBeRejected() {
        PermissionColumnRuleEntity roleGroup = stored(11L, "READ", List.of(1L), List.of(), List.of("phone"), 3L);
        PermissionColumnRuleEntity deptGroup = stored(12L, "READ", List.of(), List.of(7L), List.of(), 1L);
        given(roleGroup, deptGroup);
        SaveMenuRulesCommand command = command("READ", deptGroup,
                List.of(rule(null, List.of(1L), List.of(), List.of("nickname"))));

        assertEquals(1968, assertThrows(PermissionColumnRuleDuplicateException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
        verify(domainRepository, never()).save(any());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void unchangedRuleShouldBeLeftAlone() {
        PermissionColumnRuleEntity roleGroup = stored(11L, "READ", List.of(1L), List.of(), List.of("phone"), 3L);
        given(roleGroup);
        SaveMenuRulesCommand command = command("READ", roleGroup,
                List.of(rule(11L, List.of(1L), List.of(), List.of("phone"))));

        withSecurityContext(service.saveByMenu(null, command));
        verify(domainRepository, never()).save(any());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void changedRuleShouldBeUpdatedById() {
        PermissionColumnRuleEntity roleGroup = stored(11L, "READ", List.of(1L), List.of(), List.of("phone"), 3L);
        given(roleGroup);
        SaveMenuRulesCommand command = command("READ", roleGroup,
                List.of(rule(11L, List.of(1L), List.of(), List.of("phone", "nickname"))));

        withSecurityContext(service.saveByMenu(null, command));

        ArgumentCaptor<PermissionColumnRuleDomain> saved = ArgumentCaptor.forClass(PermissionColumnRuleDomain.class);
        verify(domainRepository).save(saved.capture());
        assertEquals(List.of("phone", "nickname"),
                saved.getValue().getPermissionColumnRuleBasicInfo().excludedFieldNames());
        assertEquals(11L, saved.getValue().getPermissionColumnRuleId().value());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void newRuleShouldBeInsertedWithoutTouchingOtherGroups() {
        PermissionColumnRuleEntity deptGroup = stored(12L, "READ", List.of(), List.of(7L), List.of("phone"), 1L);
        given(deptGroup);
        SaveMenuRulesCommand command = new SaveMenuRulesCommand();
        command.setTargetClass(VIEW);
        command.setAction("READ");
        command.setSubjectKey(fingerprint.of(row(0L, "READ", List.of(3L), List.of(), List.of("nickname"))));
        command.setVersion("0:0:0:0");
        command.setRules(List.of(rule(null, List.of(3L), List.of(), List.of("nickname"))));

        withSecurityContext(service.saveByMenu(null, command));

        verify(domainRepository).save(any());
        verify(wipeService, never()).wipeByIds(any());
        verify(domainRepository, never()).load(new PermissionColumnRuleId(12L));
    }

    @Test
    void movingARuleToOtherSubjectsShouldUpdateThatRowInPlace() {
        PermissionColumnRuleEntity deptGroup = stored(12L, "READ", List.of(), List.of(7L), List.of("phone"), 1L);
        given(deptGroup);
        SaveMenuRulesCommand command = command("READ", deptGroup,
                List.of(rule(12L, List.of(3L), List.of(), List.of("phone"))));

        withSecurityContext(service.saveByMenu(null, command));

        ArgumentCaptor<PermissionColumnRuleDomain> saved = ArgumentCaptor.forClass(PermissionColumnRuleDomain.class);
        verify(domainRepository).save(saved.capture());
        assertEquals(List.of(3L), saved.getValue().getPermissionColumnRuleBasicInfo().roleIds());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void emptyRulesShouldRevokeTheWholeGroupPhysically() {
        PermissionColumnRuleEntity roleGroup = stored(11L, "READ", List.of(1L), List.of(), List.of("phone"), 3L);
        PermissionColumnRuleEntity otherActionRow = stored(13L, "UPDATE", List.of(1L), List.of(), List.of("phone"), 2L);
        given(roleGroup, otherActionRow);
        SaveMenuRulesCommand command = command("READ", roleGroup, List.of());

        withSecurityContext(service.saveByMenu(null, command));

        ArgumentCaptor<List<Long>> wiped = ArgumentCaptor.forClass(List.class);
        verify(wipeService).wipeByIds(wiped.capture());
        assertEquals(List.of(11L), wiped.getValue());
        verify(domainRepository, never()).save(any());
    }

    @Test
    void newHiddenFieldShouldBeRejectedWholesale() {
        when(consoleScopeGuard.visibleFields(VIEW)).thenReturn(Mono.just(Set.of("id", "username")));
        PermissionColumnRuleEntity deptGroup = stored(12L, "READ", List.of(), List.of(7L), List.of(), 1L);
        given(deptGroup);
        SaveMenuRulesCommand command = new SaveMenuRulesCommand();
        command.setTargetClass(VIEW);
        command.setAction("READ");
        command.setSubjectKey(fingerprint.of(row(0L, "READ", List.of(3L), List.of(), List.of("phone"))));
        command.setVersion("0:0:0:0");
        command.setRules(List.of(rule(null, List.of(3L), List.of(), List.of("phone"))));

        assertEquals(1207, assertThrows(MenuPermissionDeniedException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
        verify(domainRepository, never()).save(any());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void hiddenFieldOmittedByConsoleShouldBeBackfilledOnSave() {
        when(consoleScopeGuard.visibleFields(VIEW)).thenReturn(Mono.just(Set.of("id", "username")));
        PermissionColumnRuleEntity deptGroup = stored(12L, "READ", List.of(), List.of(7L), List.of("phone"), 1L);
        given(deptGroup);
        SaveMenuRulesCommand command = command("READ", deptGroup,
                List.of(rule(12L, List.of(3L), List.of(), List.of())));

        withSecurityContext(service.saveByMenu(null, command));

        ArgumentCaptor<PermissionColumnRuleDomain> saved = ArgumentCaptor.forClass(PermissionColumnRuleDomain.class);
        verify(domainRepository).save(saved.capture());
        assertEquals(List.of("phone"),
                saved.getValue().getPermissionColumnRuleBasicInfo().excludedFieldNames());
        assertEquals(List.of(3L), saved.getValue().getPermissionColumnRuleBasicInfo().roleIds());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void ruleCarryingHiddenFieldsCannotBeDroppedWholesale() {
        when(consoleScopeGuard.visibleFields(VIEW)).thenReturn(Mono.just(Set.of("id", "username")));
        PermissionColumnRuleEntity roleGroup = stored(11L, "READ", List.of(1L), List.of(), List.of("phone"), 3L);
        given(roleGroup);
        SaveMenuRulesCommand command = command("READ", roleGroup, List.of());

        assertEquals(1207, assertThrows(MenuPermissionDeniedException.class,
                () -> withSecurityContext(service.saveByMenu(null, command))).getCode());
        verify(wipeService, never()).wipeByIds(any());
        verify(domainRepository, never()).save(any());
    }

    @Test
    void resubmittingAnAlreadyStoredHiddenFieldShouldBeAccepted() {
        when(consoleScopeGuard.visibleFields(VIEW)).thenReturn(Mono.just(Set.of("id", "username")));
        PermissionColumnRuleEntity roleGroup = stored(11L, "READ", List.of(1L), List.of(), List.of("phone"), 3L);
        given(roleGroup);
        SaveMenuRulesCommand command = command("READ", roleGroup,
                List.of(rule(11L, List.of(2L), List.of(), List.of("phone"))));

        withSecurityContext(service.saveByMenu(null, command));

        ArgumentCaptor<PermissionColumnRuleDomain> saved = ArgumentCaptor.forClass(PermissionColumnRuleDomain.class);
        verify(domainRepository).save(saved.capture());
        assertEquals(List.of("phone"),
                saved.getValue().getPermissionColumnRuleBasicInfo().excludedFieldNames());
        assertEquals(List.of(2L), saved.getValue().getPermissionColumnRuleBasicInfo().roleIds());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    void removingADeptShouldClearBothDeptColumnsAndWipeSubjectlessRule() {
        PermissionColumnRuleEntity both = stored(21L, "READ", List.of(), List.of(7L), List.of("phone"), 1);
        PermissionColumnRuleEntity roleToo = stored(22L, "READ", List.of(), List.of(7L), List.of("nickname"), 1);
        given(both, roleToo);
        domainById.put(22L, domain(22L, "READ", List.of(4L), List.of(7L), List.of(), List.of(), List.of("nickname")));

        service.cascadeRemoveDeptIds(List.of(7L)).block();

        verify(wipeService).wipeByIds(List.of(21L));
        verify(domainRepository).save(any());
    }

    @Test
    void legacyRowsWithoutCoordinateShouldBeSkippedByCascade() {
        PermissionColumnRuleEntity legacy = new PermissionColumnRuleEntity();
        legacy.setId(99L);
        legacy.setTargetClass("");
        legacy.setAction("READ");
        legacy.setRoleIds("[1]");
        when(repository.findAll()).thenReturn(Flux.just(legacy));

        service.cascadeRemoveRoleIds(List.of(1L)).block();

        verify(domainRepository, never()).load(any());
        verify(domainRepository, never()).save(any());
        verify(wipeService, never()).wipeByIds(any());
    }

    private void given(PermissionColumnRuleEntity... rows) {
        List<PermissionColumnRuleEntity> stored = List.of(rows);
        when(repository.findByTargetClassAndDeleteStatus(VIEW, false)).thenReturn(Flux.fromIterable(stored));
        when(repository.findAll()).thenReturn(Flux.fromIterable(stored));
        when(repository.lockIdsByTargetClassAndAction(anyString(), anyString())).thenReturn(
                Flux.fromIterable(stored.stream().map(PermissionColumnRuleEntity::getId).toList()));
        when(domainRepository.load(any())).thenAnswer(invocation -> Mono.justOrEmpty(
                domainById.get(((PermissionColumnRuleId) invocation.getArgument(0)).value())));
    }

    private final Map<Long, PermissionColumnRuleDomain> domainById = new HashMap<>();

    private PermissionColumnRuleEntity row(Long id, String action, List<Long> roleIds, List<Long> deptIds,
                                           List<String> excluded) {
        PermissionColumnRuleEntity entity = new PermissionColumnRuleEntity();
        entity.setId(id);
        entity.setTargetClass(VIEW);
        entity.setAction(action);
        entity.setRoleIds(json(roleIds));
        entity.setDeptIds(json(deptIds));
        entity.setExcludedFields(json(excluded));
        return entity;
    }

    private PermissionColumnRuleEntity stored(Long id, String action, List<Long> roleIds, List<Long> deptIds,
                                             List<String> excluded, long version) {
        PermissionColumnRuleEntity entity = row(id, action, roleIds, deptIds, excluded);
        entity.setVersion((int) version);
        domainById.put(id, domain(id, action, roleIds, deptIds, List.of(), List.of(), excluded));
        return entity;
    }

    private PermissionColumnRuleDomain domain(Long id, String action, List<Long> roleIds, List<Long> deptIds,
                                              List<Long> deptTreeIds, List<Long> userIds, List<String> excluded) {
        PermissionColumnRuleDomain domain = new PermissionColumnRuleDomain();
        domain.setPermissionColumnRuleId(new PermissionColumnRuleId(id));
        domain.setPermissionColumnRuleBasicInfo(PermissionColumnRuleBasicInfo.of(VIEW, action, roleIds, deptIds,
                deptTreeIds, List.of(), userIds, excluded));
        return domain;
    }

    private PermissionColumnRuleDomain freshDomain(PermissionColumnRuleBasicInfo basicInfo) {
        PermissionColumnRuleDomain domain = new PermissionColumnRuleDomain();
        domain.setPermissionColumnRuleId(new PermissionColumnRuleId(null));
        domain.setPermissionColumnRuleBasicInfo(basicInfo);
        return domain;
    }

    private SaveMenuRulesCommand.RuleItem rule(Long id, List<Long> roleIds, List<Long> deptIds,
                                               List<String> excluded) {
        SaveMenuRulesCommand.RuleItem item = new SaveMenuRulesCommand.RuleItem();
        item.setId(id);
        item.setRoleIds(roleIds);
        item.setDeptIds(deptIds);
        item.setExcludedFields(excluded);
        return item;
    }

    private SaveMenuRulesCommand command(String action, PermissionColumnRuleEntity groupRow,
                                        List<SaveMenuRulesCommand.RuleItem> rules) {
        SaveMenuRulesCommand command = new SaveMenuRulesCommand();
        command.setTargetClass(VIEW);
        command.setAction(action);
        command.setSubjectKey(fingerprint.of(groupRow));
        command.setVersion(RuleVersionStamp.of(List.of(groupRow)));
        command.setRules(rules);
        return command;
    }

    private SaveMenuRulesCommand payload(String action, List<Long> roleIds, List<Long> deptIds,
                                         List<String> excluded) {
        SaveMenuRulesCommand command = new SaveMenuRulesCommand();
        command.setTargetClass(VIEW);
        command.setAction(action);
        command.setSubjectKey("role:1|dept:|deptTree:|post:|user:");
        command.setVersion("0:0:0:0");
        command.setRules(List.of(rule(null, roleIds, deptIds, excluded)));
        return command;
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Wraps a Mono with the reactive security context so that {@code ReactiveSecurityUtils.getCurrentUserId()}
     * can resolve the test user.
     */
    private <T> T withSecurityContext(Mono<T> mono) {
        AuthUser testUser = new AuthUser();
        testUser.setUserId(new UserId(1L));
        testUser.setUsername("test");
        testUser.setLockStatus(false);
        testUser.setRoles(List.of("admin"));
        testUser.setPermissions(List.of());
        testUser.setMenuIds(List.of(1L, 2L, 3L));
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                testUser, null, testUser.getAuthorities());
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        return mono.contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(securityContext))).block();
    }
}
