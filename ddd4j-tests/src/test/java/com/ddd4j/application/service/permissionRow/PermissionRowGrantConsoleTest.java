package com.ddd4j.application.service.permissionRow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.application.service.menu.SysMenuQueryService;
import com.ddd4j.application.service.permissionColumn.ScannedClass;
import com.ddd4j.application.service.permissionColumn.ScanBaseline;
import com.ddd4j.application.service.permissionColumn.dto.DataClassSummaryView;
import com.ddd4j.application.service.permissionRow.dto.GrantConsoleView;
import com.ddd4j.application.service.permissionRow.dto.PermissionRowViewMapStruct;
import com.ddd4j.infrastructure.persistence.entity.PermissionRowEntity;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionRowRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionScopeRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 授权控制台读模型（序号 14 / F6 写侧的配套读路径）：数据范围区要能自己列出可选数据类、
 * 按数据类回显已存范围，并且把"类已失效"这种情况显示出来而不是藏掉。
 */
class PermissionRowGrantConsoleTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private static final String COMMAND = "com.ddd4j.application.service.user.dto.SysUserCommand";

    private static final String STALE = "com.ddd4j.application.service.dept.dto.SysDeptView";

    private final PermissionRowRepository permissionRowRepository = mock(PermissionRowRepository.class);

    private final PermissionScopeRepository permissionScopeRepository = mock(PermissionScopeRepository.class);

    private final ScanBaseline scanBaseline = mock(ScanBaseline.class);

    private PermissionRowQueryService service;

    @BeforeEach
    void wireMocks() {
        ScanBaseline.ScanResult result = new ScanBaseline.ScanResult(
                Map.of(
                        VIEW, scanned(VIEW, ScannedClass.Source.VIEW),
                        COMMAND, scanned(COMMAND, ScannedClass.Source.COMMAND)),
                Map.of("/sys/user", Set.of(VIEW, COMMAND)),
                System.currentTimeMillis(), 12L);
        when(scanBaseline.current()).thenReturn(result);
        when(scanBaseline.scanned(VIEW)).thenReturn(Optional.of(scanned(VIEW, ScannedClass.Source.VIEW)));
        when(scanBaseline.scanned(STALE)).thenReturn(Optional.empty());

        SysMenuQueryService sysMenuQueryService = mock(SysMenuQueryService.class);
        when(sysMenuQueryService.getMenuTreeWithPermission()).thenReturn(Mono.just(List.of()));

        service = new PermissionRowQueryService(mock(R2dbcEntityTemplate.class),
                mock(PermissionRowViewMapStruct.class), sysMenuQueryService,
                permissionRowRepository, permissionScopeRepository, scanBaseline,
                mock(SysRoleRepository.class), mock(RowScopeResolver.class), new ObjectMapper());
    }

    private ScannedClass scanned(String className, ScannedClass.Source source) {
        return new ScannedClass(className, source, List.of("id", "username"), Set.of("username"),
                Set.of("id"), Set.of("/sys/user"));
    }

    @Test
    @DisplayName("清单只给读侧 View 类：Command 类摆进行范围列表等于允许配一条永不命中的规则")
    void scopeClassesShouldExcludeCommand() {
        given(List.of(), List.of());

        GrantConsoleView view = service.grantConsole(1L).block();

        List<String> classes = view.getScopeClasses().stream()
                .map(DataClassSummaryView::getTargetClass)
                .toList();
        assertEquals(List.of(VIEW), classes);
        assertTrue(view.getScopeClasses().get(0).isKnown());
    }

    @Test
    @DisplayName("范围按数据类回显，四维度从 JSON 数组读回")
    void classScopesShouldBeKeyedByTargetClass() {
        given(List.of(), List.of(scope(1L, VIEW, "[1752035902832000]", null, null, "[1750159448591]")));

        GrantConsoleView view = service.grantConsole(1L).block();

        assertEquals(List.of(1752035902832000L), view.getClassScopes().get(VIEW).getDeptIds());
        assertEquals(List.of(1750159448591L), view.getClassScopes().get(VIEW).getUserIds());
        assertTrue(view.getClassScopes().get(VIEW).getDeptTreeIds().isEmpty());
    }

    @Test
    @DisplayName("库里已存但扫描清单里没有的类：照样列出并标 known=false，摆在末尾")
    void storedClassOutsideBaselineShouldBeListedAsStale() {
        given(List.of(), List.of(scope(1L, STALE, "[1752035019016000]", null, null, null),
                scope(2L, VIEW, null, null, null, null)));

        GrantConsoleView view = service.grantConsole(1L).block();

        List<DataClassSummaryView> options = view.getScopeClasses();
        assertEquals(2, options.size());
        assertEquals(VIEW, options.get(0).getTargetClass());
        assertEquals(STALE, options.get(1).getTargetClass());
        assertFalse(options.get(1).isKnown(), "失效类必须标出来，否则界面看起来像\"范围没保存上\"");
        assertEquals("SysDeptView", options.get(1).getSimpleName());
    }

    @Test
    @DisplayName("戳跨两张表：只有范围行的角色，戳也不能是空集合的 0:0:0")
    void versionShouldCoverScopeRows() {
        given(List.of(), List.of(scope(1L, VIEW, "[1752035019016000]", null, null, null)));

        GrantConsoleView view = service.grantConsole(1L).block();

        assertEquals("1:1:0", view.getVersion());
    }

    private void given(List<PermissionRowEntity> grants, List<PermissionScopeEntity> scopes) {
        when(permissionRowRepository.findByRoleIdAndDeleteStatus(1L, false))
                .thenReturn(Flux.fromIterable(grants));
        when(permissionScopeRepository.findByRoleIdInAndDeleteStatus(anyCollection(), any()))
                .thenReturn(Flux.fromIterable(scopes));
    }

    private PermissionScopeEntity scope(Long id, String targetClass, String deptIds, String deptTreeIds,
                                        String postIds, String userIds) {
        PermissionScopeEntity entity = new PermissionScopeEntity();
        entity.setId(id);
        entity.setRoleId(1L);
        entity.setTargetClass(targetClass);
        entity.setDeptIds(deptIds);
        entity.setDeptTreeIds(deptTreeIds);
        entity.setPostIds(postIds);
        entity.setUserIds(userIds);
        entity.setDeleteStatus(false);
        entity.setVersion(1);
        return entity;
    }

}
