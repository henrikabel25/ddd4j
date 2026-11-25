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
import com.ddd4j.application.service.permissionMenu.MenuScopeValidator;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionColumnRuleRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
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

/**
 * 保存路径用例（序号 5 / F1+F7）：坐标是 (数据类, 动作, 主体组)，一次提交只整组替换其中一组。
 * 关注三件事——<b>拒绝分支一个都不能写脏库</b>（1971/1972/1973/1974/1968/版本冲突）、
 * <b>整组替换的三条分支</b>（插入/更新/物理撤销）、<b>别的主体组不受牵连</b>。
 */
class PermissionColumnRuleCommandServiceSaveTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final RuleSubjectFingerprint fingerprint = new RuleSubjectFingerprint(objectMapper);

    private PermissionColumnRuleDomainRepository domainRepository;

    private PermissionColumnRuleDomainFactory factory;

    private WipePermissionColumnRuleDomainService wipeService;

    private PermissionColumnRuleRepository repository;

    private ScanBaseline scanBaseline;

    private PermissionColumnRuleCommandService service;

    @BeforeEach
    void wireMocks() {
        domainRepository = mock(PermissionColumnRuleDomainRepository.class);
        factory = mock(PermissionColumnRuleDomainFactory.class);
        wipeService = mock(WipePermissionColumnRuleDomainService.class);
        repository = mock(PermissionColumnRuleRepository.class);
        scanBaseline = mock(ScanBaseline.class);
        ReactiveRedisCacheHelper cacheHelper = mock(ReactiveRedisCacheHelper.class);
        MenuScopeValidator menuScopeValidator = mock(MenuScopeValidator.class);
        OwnerRoleChecker ownerRoleChecker = mock(OwnerRoleChecker.class);
        SysMenuRepository sysMenuRepository = mock(SysMenuRepository.class);
        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(false));
        when(menuScopeValidator.isAuthorizedForCurrentUser(any())).thenReturn(Mono.just(true));
        service = new PermissionColumnRuleCommandService(domainRepository, factory,
                mock(DeletePermissionColumnRuleDomainService.class), mock(RestorePermissionColumnRuleDomainService.class),
                wipeService, repository, cacheHelper, scanBaseline, fingerprint, menuScopeValidator, ownerRoleChecker, sysMenuRepository,
                mock(com.ddd4j.application.service.permissionColumn.ColumnInventoryScanner.class));

        // 字段面 = 扫描产物：username 必填、id 结构字段，两者都不许打叉；phone/nickname 可以。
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

    // ------------------------------------------------------------------ 拒绝分支：一条都不写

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
        // 库内已有主体组 role:[1] 的行；本次替换的是 dept:[7] 那一组，却夹带一条 role:[1] 的规则 → 1968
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

    // ------------------------------------------------------------------ 整组替换的三条分支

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
        // 库里只有 dept:[7] 那一组；本次保存的是 role:[3] 这个空组（版本戳 0:0:0）→ 只插入，别的组原样不动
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
        // 主体从 dept:[7] 改成 role:[3]：同一行内容更新（撤销+新建会把 id 与审计轨迹抹掉）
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

    // ------------------------------------------------------------------ 级联清理

    @Test
    void removingADeptShouldClearBothDeptColumnsAndWipeSubjectlessRule() {
        PermissionColumnRuleEntity both = stored(21L, "READ", List.of(), List.of(7L), List.of("phone"), 1);
        PermissionColumnRuleEntity roleToo = stored(22L, "READ", List.of(), List.of(7L), List.of("nickname"), 1);
        given(both, roleToo);
        // 22 那条另有角色主体，摘掉部门后仍成立 → 更新；21 那条主体空了 → 物理删除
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

    // ------------------------------------------------------------------ 造数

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

    /**
     * 造一行库内既有规则：实体行（指纹与版本戳的来源）+ 它对应的聚合（load 返回值），两者同一条内容。
     */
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

    /**
     * 按 {@code ruleConsole} 的口径组装载荷：主体组指纹与该组版本戳都由当前库内行算出（前端原样回传）。
     */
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

    /**
     * 拒绝分支用的载荷：所有校验都发生在版本比对之前，坐标两项占位即可。
     */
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
