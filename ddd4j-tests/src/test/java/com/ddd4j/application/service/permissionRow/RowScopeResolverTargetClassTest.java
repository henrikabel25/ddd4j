package com.ddd4j.application.service.permissionRow;

import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.user.UserId;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.ddd4j.infrastructure.persistence.entity.PermissionScopeEntity;
import com.ddd4j.infrastructure.persistence.entity.SysRoleEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.PermissionScopeRepository;
import com.ddd4j.infrastructure.persistence.r2dbc.SysRoleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

class RowScopeResolverTargetClassTest {

    private static final String VIEW = "com.ddd4j.application.service.user.dto.SysUserView";

    private SysRoleRepository sysRoleRepository;
    private PermissionScopeRepository permissionScopeRepository;
    private ReactiveRedisCacheHelper reactiveRedisCacheHelper;
    private ObjectMapper objectMapper;
    private RowScopeResolver resolver;

    @BeforeEach
    void setUp() {
        sysRoleRepository = Mockito.mock(SysRoleRepository.class);
        permissionScopeRepository = Mockito.mock(PermissionScopeRepository.class);
        reactiveRedisCacheHelper = Mockito.mock(ReactiveRedisCacheHelper.class);
        objectMapper = new ObjectMapper();
        
        // Mock cache to bypass caching and go straight to DB
        Mockito.when(reactiveRedisCacheHelper.getOrLoad(Mockito.anyString(), Mockito.any(), Mockito.any(Duration.class), Mockito.any(Supplier.class)))
                .thenAnswer(invocation -> {
                    Supplier<?> supplier = invocation.getArgument(3);
                    return Mono.fromSupplier(supplier).flatMap(m -> (Mono) m);
                });
        
        resolver = new RowScopeResolver(null, sysRoleRepository, null, permissionScopeRepository,
                reactiveRedisCacheHelper, objectMapper, null);
    }

    @Test
    void resolveWithNullTargetClassShouldReturnEmpty() {
        AuthUser authUser = new AuthUser();
        authUser.setUserId(new UserId(1L));
        authUser.setUsername("zhangsan");
        StepVerifier.create(resolver.resolve(authUser, (String) null))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertEquals(Set.of(), result.getVisibleUsernames()))
                .verifyComplete();
    }

    @Test
    void resolveWithBlankTargetClassShouldReturnEmpty() {
        AuthUser authUser = new AuthUser();
        authUser.setUserId(new UserId(1L));
        authUser.setUsername("zhangsan");
        StepVerifier.create(resolver.resolve(authUser, ""))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertEquals(Set.of(), result.getVisibleUsernames()))
                .verifyComplete();
    }

    @Test
    void resolveWithAdminShouldReturnAll() {
        AuthUser admin = new AuthUser();
        admin.setUserId(new UserId(1L));
        admin.setUsername("admin");
        admin.setRoles(List.of("ADMIN"));
        StepVerifier.create(resolver.resolve(admin, "com.example.SysUserView"))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isAll()))
                .verifyComplete();
    }

    @Test
    void resolveWithNoRolesShouldReturnEmpty() {
        AuthUser user = new AuthUser();
        user.setUserId(new UserId(1L));
        user.setUsername("zhangsan");
        user.setRoles(List.of());

        StepVerifier.create(resolver.resolve(user, "com.example.SysUserView"))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertEquals(Set.of(), result.getVisibleUsernames()))
                .verifyComplete();
    }

    @Test
    void resolveWithNonExistentRoleShouldReturnEmpty() {
        AuthUser user = new AuthUser();
        user.setUserId(new UserId(1L));
        user.setUsername("zhangsan");
        user.setRoles(List.of("ROLE_NONEXISTENT"));
        
        Mockito.when(sysRoleRepository.findByRoleCodeAndDeleteStatusFalse("ROLE_NONEXISTENT"))
                .thenReturn(Mono.empty());

        StepVerifier.create(resolver.resolve(user, "com.example.SysUserView"))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertEquals(Set.of(), result.getVisibleUsernames()))
                .verifyComplete();
    }

    /**
     * N28：本数据类没配过范围行 = 不限制。坐标合法却没行，是"没人配过"，
     * 判成空结果会让只带菜单授权的角色在上线当天列表全空。
     */
    @Test
    void mergeScopesWithoutRowsShouldReturnAll() {
        StepVerifier.create(resolver.mergeScopes(List.of()))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isAll()))
                .verifyComplete();
        StepVerifier.create(resolver.mergeScopes(null))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isAll()))
                .verifyComplete();
    }

    @Test
    void resolveWithoutScopeRowShouldReturnAll() {
        stubEditorRole();
        Mockito.when(permissionScopeRepository.findByRoleIdInAndTargetClassAndDeleteStatus(
                Mockito.anyCollection(), Mockito.eq(VIEW), Mockito.eq(false)))
                .thenReturn(Flux.empty());

        StepVerifier.create(resolver.resolve(editor(), VIEW))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isAll()))
                .verifyComplete();
    }

    /** 零行与"存在一行但四维全空"必须同为 ALL（建表注释同一条口径）。 */
    @Test
    void resolveWithAllEmptyColumnScopeRowShouldReturnAll() {
        stubEditorRole();
        PermissionScopeEntity row = new PermissionScopeEntity();
        row.setRoleId(2000L);
        row.setTargetClass(VIEW);
        Mockito.when(permissionScopeRepository.findByRoleIdInAndTargetClassAndDeleteStatus(
                Mockito.anyCollection(), Mockito.eq(VIEW), Mockito.eq(false)))
                .thenReturn(Flux.just(row));

        StepVerifier.create(resolver.resolve(editor(), VIEW))
                .assertNext(result -> org.junit.jupiter.api.Assertions.assertTrue(result.isAll()))
                .verifyComplete();
    }

    /** 与 N28 相反的一边：坐标缺失（targetClass 为空）仍是空结果，两种"空"不能混成一个。 */
    @Test
    void resolveWithoutTargetClassShouldStayFailClosed() {
        stubEditorRole();
        Mockito.when(permissionScopeRepository.findByRoleIdInAndTargetClassAndDeleteStatus(
                Mockito.anyCollection(), Mockito.any(), Mockito.eq(false)))
                .thenReturn(Flux.empty());

        StepVerifier.create(resolver.resolve(editor(), null))
                .assertNext(result -> {
                    org.junit.jupiter.api.Assertions.assertFalse(result.isAll());
                    org.junit.jupiter.api.Assertions.assertEquals(Set.of(), result.getVisibleUsernames());
                })
                .verifyComplete();
    }

    private void stubEditorRole() {
        SysRoleEntity role = new SysRoleEntity();
        role.setId(2000L);
        role.setRoleCode("editor");
        role.setRoleName("编辑");
        Mockito.when(sysRoleRepository.findByRoleCodeAndDeleteStatusFalse("editor"))
                .thenReturn(Mono.just(role));
    }

    private AuthUser editor() {
        AuthUser user = new AuthUser();
        user.setUserId(new UserId(1L));
        user.setUsername("zhangsan");
        user.setRoles(List.of("editor"));
        return user;
    }
}
