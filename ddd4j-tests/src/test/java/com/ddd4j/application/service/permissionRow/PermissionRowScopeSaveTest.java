package com.ddd4j.application.service.permissionRow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.permissionColumn.ScannedClass;
import com.ddd4j.application.service.permissionColumn.ScanBaseline;
import com.ddd4j.application.service.permissionRow.dto.SaveRoleGrantsCommand;
import com.ddd4j.application.service.role.OwnerRoleChecker;
import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.permissionRow.DeletePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.PermissionRowBasicInfo;
import com.ddd4j.domain.permissionRow.PermissionRowDomain;
import com.ddd4j.domain.permissionRow.PermissionRowDomainFactory;
import com.ddd4j.domain.permissionRow.PermissionRowDomainRepository;
import com.ddd4j.domain.permissionRow.PermissionRowId;
import com.ddd4j.domain.permissionRow.RestorePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.WipePermissionRowDomainService;
import com.ddd4j.domain.permissionRow.exception.PermissionRowScopeDuplicateException;
import com.ddd4j.domain.permissionRow.exception.PermissionRowVersionConflictException;
import com.ddd4j.domain.permissionRow.exception.PermissionScopeTargetClassInvalidException;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionScopeRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysMenuRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 行范围写路径（序号 14 / F6 写侧）：坐标从菜单换成数据类以后，一次 {@code saveByRole} 同时整组替换
 * "能不能进"（permission_row）与"能看哪些行"（permission_scope）。
 * 关注四件事——<b>非法类名一条都不写</b>（1977，写进去就是"配了不生效"）、
 * <b>四列全空要留行</b>（那是"该类全部可见"的有效配置，不是没配）、
 * <b>老范围列不许被洗掉</b>（本期只停写不删列，迁移脚本靠它搬数据）、
 * <b>只改范围也算改过</b>（版本戳跨两张表，否则并发覆盖没人发现）。
 */
class PermissionRowScopeSaveTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private static final String COMMAND = "com.ddd4j.application.service.user.dto.SysUserCommand";

    private static final Long ROLE_ID = 1751962317100000L;

    private static final Long MENU_ID = 1800000000000100L;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private PermissionRowDomainRepository domainRepository;

    private WipePermissionRowDomainService wipeService;

    private PermissionRowRepository permissionRowRepository;

    private PermissionScopeRepository permissionScopeRepository;

    private ScanBaseline scanBaseline;

    private final Map<Long, PermissionRowDomain> domainById = new HashMap<>();

    private PermissionRowCommandService service;

    @BeforeEach
    void wireMocks() {
        domainRepository = mock(PermissionRowDomainRepository.class);
        wipeService = mock(WipePermissionRowDomainService.class);
        permissionRowRepository = mock(PermissionRowRepository.class);
        permissionScopeRepository = mock(PermissionScopeRepository.class);
        scanBaseline = mock(ScanBaseline.class);

        SysMenuRepository sysMenuRepository = mock(SysMenuRepository.class);
        SysRoleRepository sysRoleRepository = mock(SysRoleRepository.class);
        ReactiveRedisCacheHelper cacheHelper = mock(ReactiveRedisCacheHelper.class);
        OwnerRoleChecker ownerRoleChecker = mock(OwnerRoleChecker.class);

        when(ownerRoleChecker.hasOwnerRole(any())).thenReturn(Mono.just(true));
        when(sysRoleRepository.lockByIdForUpdate(any())).thenReturn(Mono.just(ROLE_ID));
        when(sysMenuRepository.findByIdInAndDeleteStatus(anyCollection(), anyBoolean()))
                .thenReturn(Flux.just(pageNode(MENU_ID)));
        when(cacheHelper.deleteCache(anyString())).thenReturn(Mono.empty());

        when(scanBaseline.scanned(VIEW)).thenReturn(Optional.of(scanned(VIEW, ScannedClass.Source.VIEW)));
        when(scanBaseline.scanned(COMMAND)).thenReturn(Optional.of(scanned(COMMAND, ScannedClass.Source.COMMAND)));

        when(permissionRowRepository.findByRoleIdAndDeleteStatus(ROLE_ID, false)).thenReturn(Flux.empty());
        when(permissionScopeRepository.findByRoleIdInAndDeleteStatus(anyCollection(), any())).thenReturn(Flux.empty());
        when(permissionScopeRepository.save(any())).thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        when(domainRepository.save(any())).thenReturn(Mono.just(1L));
        when(wipeService.wipeByIds(any())).thenReturn(Mono.empty());
        when(domainRepository.load(any())).thenAnswer(invocation -> Mono.justOrEmpty(
                domainById.get(((PermissionRowId) invocation.getArgument(0)).value())));

        PermissionRowDomainFactory factory = mock(PermissionRowDomainFactory.class);
        when(factory.newInstance(any())).thenAnswer(invocation -> {
            PermissionRowDomain domain = new PermissionRowDomain();
            domain.setPermissionRowId(new PermissionRowId(null));
            domain.setPermissionRowBasicInfo(invocation.getArgument(0));
            return domain;
        });

        service = new PermissionRowCommandService(domainRepository, factory,
                mock(DeletePermissionRowDomainService.class), mock(RestorePermissionRowDomainService.class),
                wipeService, permissionRowRepository, permissionScopeRepository, sysMenuRepository,
                sysRoleRepository, cacheHelper, ownerRoleChecker, scanBaseline, objectMapper);
    }

    @Test
    @DisplayName("类名不在扫描清单里 → 1977，一行都不写")
    void classOutsideScanBaselineShouldBeRejected() {
        SaveRoleGrantsCommand command = command(List.of(), List.of(scope("com.example.GoneView", List.of())),
                List.of(), List.of());

        assertEquals(1977, assertThrows(PermissionScopeTargetClassInvalidException.class,
                () -> withSecurityContext(service.saveByRole(command))).getCode());
        verify(permissionScopeRepository, never()).save(any());
    }

    @Test
    @DisplayName("指向写侧 Command 类 → 1977：运行期只按 XxxView 匹配，写进去等于没写")
    void commandClassShouldNotBeAScopeTarget() {
        SaveRoleGrantsCommand command = command(List.of(grant(MENU_ID)), List.of(scope(COMMAND, List.of())),
                List.of(), List.of());

        assertEquals(1977, assertThrows(PermissionScopeTargetClassInvalidException.class,
                () -> withSecurityContext(service.saveByRole(command))).getCode());
        verify(permissionScopeRepository, never()).save(any());
    }

    @Test
    @DisplayName("四列全空的范围行要落库：那是“全部可见”的有效配置，删行等于“从未配置”")
    void emptyScopeShouldStillBeStoredAsOneRow() {
        SaveRoleGrantsCommand command = command(List.of(grant(MENU_ID)), List.of(scope(VIEW, List.of())),
                List.of(), List.of());

        withSecurityContext(service.saveByRole(command));

        PermissionScopeEntity saved = captureSaved();
        assertEquals(VIEW, saved.getTargetClass());
        assertEquals(ROLE_ID, saved.getRoleId());
        assertNull(saved.getDeptIds());
        assertNull(saved.getDeptTreeIds());
        assertNull(saved.getPostIds());
        assertNull(saved.getUserIds());
        assertTrue(Boolean.FALSE.equals(saved.getDeleteStatus()), "新范围行必须是未删除状态");
    }

    @Test
    @DisplayName("四个维度按 JSON 数组写入，格式与 permission_row 一致（RowScopeResolver.parseIds 读得回来）")
    void scopeDimensionsShouldBeWrittenAsJsonArrays() {
        SaveRoleGrantsCommand.ScopeItem item = scope(VIEW, List.of(1752035902832000L));
        item.setDeptTreeIds(List.of(1752035019016000L));
        item.setPostIds(List.of(1785421029934000L));
        item.setUserIds(List.of(1750159448591L));

        withSecurityContext(service.saveByRole(command(List.of(grant(MENU_ID)), List.of(item),
                List.of(), List.of())));

        PermissionScopeEntity saved = captureSaved();
        assertEquals("[1752035902832000]", saved.getDeptIds());
        assertEquals("[1752035019016000]", saved.getDeptTreeIds());
        assertEquals("[1785421029934000]", saved.getPostIds());
        assertEquals("[1750159448591]", saved.getUserIds());
    }

    @Test
    @DisplayName("与库内完全一致的范围行不重新 save：否则每次保存都推高版本戳，“我没改”与“他人改过”分不开")
    void unchangedScopeRowShouldNotBeRewritten() {
        PermissionScopeEntity stored = storedScope(1L, VIEW, List.of(1752035902832000L));
        givenScopes(stored);

        withSecurityContext(service.saveByRole(
                command(List.of(grant(MENU_ID)), List.of(scope(VIEW, List.of(1752035902832000L))),
                        List.of(), List.of(stored))));

        verify(permissionScopeRepository).findByRoleIdInAndDeleteStatus(anyCollection(), any());
        verify(permissionScopeRepository, never()).save(any());
    }

    @Test
    @DisplayName("本次没提交的数据类 = 撤销该数据类的范围：软删（本表无唯一键，不必物理删）")
    void missingScopeRowShouldBeSoftDeleted() {
        PermissionScopeEntity stored = storedScope(1L, VIEW, List.of(1752035902832000L));
        givenScopes(stored);

        withSecurityContext(service.saveByRole(command(List.of(grant(MENU_ID)), List.of(),
                List.of(), List.of(stored))));

        ArgumentCaptor<PermissionScopeEntity> captor = ArgumentCaptor.forClass(PermissionScopeEntity.class);
        verify(permissionScopeRepository).save(captor.capture());
        assertTrue(Boolean.TRUE.equals(captor.getValue().getDeleteStatus()), "撤销范围要走逻辑删除");
    }

    @Test
    @DisplayName("一次提交里同一个数据类出现两次 → 1952，不写")
    void duplicateTargetClassShouldBeRejected() {
        SaveRoleGrantsCommand command = command(List.of(grant(MENU_ID)),
                List.of(scope(VIEW, List.of(1L)), scope(VIEW, List.of(2L))), List.of(), List.of());

        assertEquals(1952, assertThrows(PermissionRowScopeDuplicateException.class,
                () -> withSecurityContext(service.saveByRole(command))).getCode());
        verify(permissionScopeRepository, never()).save(any());
    }

    @Test
    @DisplayName("同一维度内 id 重复 → 1952")
    void duplicatedIdInsideOneDimensionShouldBeRejected() {
        SaveRoleGrantsCommand command = command(List.of(grant(MENU_ID)),
                List.of(scope(VIEW, List.of(1752035902832000L, 1752035902832000L))), List.of(), List.of());

        assertEquals(1952, assertThrows(PermissionRowScopeDuplicateException.class,
                () -> withSecurityContext(service.saveByRole(command))).getCode());
    }

    @Test
    @DisplayName("已有授权行不再被写：老范围列（迁移前的唯一数据来源）停写后必须原样留在库里")
    void legacyScopeColumnsOnExistingGrantShouldStayUntouched() {
        PermissionRowEntity legacy = legacyRow(11L, "[1752035019016000]");
        domainById.put(11L, grantDomain(11L, MENU_ID, List.of(1752035019016000L)));
        when(permissionRowRepository.findByRoleIdAndDeleteStatus(ROLE_ID, false)).thenReturn(Flux.just(legacy));

        // 新口径的载荷：勾选同一个菜单，但 grants 里四个范围列一个都不带
        withSecurityContext(service.saveByRole(command(List.of(grant(MENU_ID)), List.of(),
                List.of(legacy), List.of())));

        verify(domainRepository, never()).save(any());
        verify(wipeService, never()).wipeByIds(any());
    }

    @Test
    @DisplayName("只改范围行也算改过集合：拿改动前的戳重放 → 1957")
    void stampShouldCoverScopeRows() {
        PermissionRowEntity grantRow = legacyRow(11L, null);
        PermissionScopeEntity stored = storedScope(1L, VIEW, List.of());
        givenGrants(grantRow);
        givenScopes(stored);

        String stale = GrantVersionStamp.of(List.of(grantRow));
        assertTrue(!stale.equals(GrantVersionStamp.of(List.of(grantRow), List.of(stored))),
                "戳必须跨两张表，否则改范围不碰授权行时并发覆盖无人发现");

        SaveRoleGrantsCommand command = command(List.of(grant(MENU_ID)), List.of(scope(VIEW, List.of())), stale);
        assertThrows(PermissionRowVersionConflictException.class, () -> withSecurityContext(service.saveByRole(command)));
    }

    // ------------------------------------------------------------------ 组装

    private SysMenuEntity pageNode(Long id) {
        SysMenuEntity menu = new SysMenuEntity();
        menu.setId(id);
        menu.setMenuType(2);
        return menu;
    }

    private ScannedClass scanned(String className, ScannedClass.Source source) {
        return new ScannedClass(className, source, List.of("id", "username"), Set.of("username"),
                Set.of("id"), Set.of("/sys/user"));
    }

    private SaveRoleGrantsCommand.GrantItem grant(Long menuId) {
        SaveRoleGrantsCommand.GrantItem item = new SaveRoleGrantsCommand.GrantItem();
        item.setMenuId(menuId);
        return item;
    }

    private SaveRoleGrantsCommand.ScopeItem scope(String targetClass, List<Long> deptIds) {
        SaveRoleGrantsCommand.ScopeItem item = new SaveRoleGrantsCommand.ScopeItem();
        item.setTargetClass(targetClass);
        item.setDeptIds(deptIds);
        return item;
    }

    /**
     * 戳按"当前库内该角色的授权行 + 范围行"现算，与 {@code grantConsole} 回传给界面的口径一致。
     */
    private SaveRoleGrantsCommand command(List<SaveRoleGrantsCommand.GrantItem> grants,
                                          List<SaveRoleGrantsCommand.ScopeItem> scopes,
                                          List<PermissionRowEntity> currentGrants,
                                          List<PermissionScopeEntity> currentScopes) {
        return command(grants, scopes, GrantVersionStamp.of(currentGrants, currentScopes));
    }

    private SaveRoleGrantsCommand command(List<SaveRoleGrantsCommand.GrantItem> grants,
                                          List<SaveRoleGrantsCommand.ScopeItem> scopes, String version) {
        SaveRoleGrantsCommand command = new SaveRoleGrantsCommand();
        command.setRoleId(ROLE_ID);
        command.setVersion(version);
        command.setGrants(grants);
        command.setScopes(scopes);
        return command;
    }

    private PermissionRowEntity legacyRow(Long id, String deptIdsJson) {
        PermissionRowEntity entity = new PermissionRowEntity();
        entity.setId(id);
        entity.setRoleId(ROLE_ID);
        entity.setMenuId(MENU_ID);
        entity.setDeptIds(deptIdsJson);
        entity.setVersion(1);
        return entity;
    }

    private PermissionRowDomain grantDomain(Long id, Long menuId, List<Long> legacyDeptIds) {
        PermissionRowDomain domain = new PermissionRowDomain();
        domain.setPermissionRowId(new PermissionRowId(id));
        domain.setPermissionRowBasicInfo(new PermissionRowBasicInfo(ROLE_ID, menuId, legacyDeptIds,
                List.of(), List.of(), List.of()));
        return domain;
    }

    private PermissionScopeEntity storedScope(Long id, String targetClass, List<Long> deptIds) {
        PermissionScopeEntity entity = new PermissionScopeEntity();
        entity.setId(id);
        entity.setRoleId(ROLE_ID);
        entity.setTargetClass(targetClass);
        entity.setDeptIds(json(deptIds));
        entity.setDeleteStatus(false);
        entity.setVersion(1);
        return entity;
    }

    private void givenScopes(PermissionScopeEntity... rows) {
        when(permissionScopeRepository.findByRoleIdInAndDeleteStatus(anyCollection(), any()))
                .thenReturn(Flux.just(rows));
    }

    private void givenGrants(PermissionRowEntity... rows) {
        when(permissionRowRepository.findByRoleIdAndDeleteStatus(ROLE_ID, false)).thenReturn(Flux.just(rows));
    }

    private PermissionScopeEntity captureSaved() {
        ArgumentCaptor<PermissionScopeEntity> captor = ArgumentCaptor.forClass(PermissionScopeEntity.class);
        verify(permissionScopeRepository).save(captor.capture());
        return captor.getValue();
    }

    private String json(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (JsonProcessingException ex) {
            throw new RuntimeException(ex);
        }
    }

    private <T> T withSecurityContext(Mono<T> mono) {
        AuthUser testUser = new AuthUser();
        testUser.setUserId(new UserId(1L));
        testUser.setUsername("admin");
        testUser.setLockStatus(false);
        testUser.setRoles(List.of("owner"));
        testUser.setPermissions(List.of());
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                testUser, null, testUser.getAuthorities());
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        return mono.contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(securityContext))).block();
    }
}
