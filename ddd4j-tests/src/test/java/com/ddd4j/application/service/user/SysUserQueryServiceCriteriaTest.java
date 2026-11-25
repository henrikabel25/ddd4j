package com.ddd4j.application.service.user;

import com.ddd4j.application.service.permissionColumn.ColumnCriteriaGuard;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.user.dto.SysUserPageQuery;
import com.ddd4j.application.service.user.dto.SysUserView;
import com.ddd4j.application.service.user.dto.SysUserViewMapStruct;
import com.ddd4j.domain.permissionColumn.exception.PermissionColumnCriteriaLockedException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 钉住 F4 接线的一条顺序：<b>条件侧守卫必须赶在任何一次碰库之前</b>（A3 要的是"明确报错"，
 * 不是"查完了再把结果吞掉"）。
 * <p>{@code SysUserQueryService.index} 里 {@code buildIndexBaseCriteria(query)} 只是拼 Criteria 对象、
 * 不发 SQL，真正的第一次库访问是 {@code rowScopeResolver.resolve(menuId)} 之后那条 select；
 * 所以这里断言的是 {@link R2dbcEntityTemplate} 一次都没被用过。
 */
class SysUserQueryServiceCriteriaTest {

    @Test
    @SuppressWarnings("unchecked")
    void hiddenConditionIsRejectedBeforeAnyDatabaseAccess() {
        R2dbcEntityTemplate template = Mockito.mock(R2dbcEntityTemplate.class);
        RowScopeResolver rowScopeResolver = Mockito.mock(RowScopeResolver.class);
        ColumnCriteriaGuard guard = Mockito.mock(ColumnCriteriaGuard.class);
        Mockito.when(guard.rejectIfHidden(ArgumentMatchers.eq(SysUserView.class),
                        ArgumentMatchers.<Map<String, Object>>any()))
                .thenReturn(Mono.error(new PermissionColumnCriteriaLockedException("phone")));
        // 万一顺序写反（守卫没拦在前面），这里给一个一眼能认出来的错误，而不是静默查库。
        Mockito.when(rowScopeResolver.resolve(ArgumentMatchers.any()))
                .thenReturn(Mono.error(new AssertionError("rowScopeResolver 被订阅了：守卫没有跑在库之前")));

        SysUserQueryService service = new SysUserQueryService(template,
                Mockito.mock(SysUserViewMapStruct.class), rowScopeResolver, guard);
        SysUserPageQuery query = new SysUserPageQuery();
        query.setPhone("138");
        query.setPageNum(1);
        query.setPageSize(10);

        StepVerifier.create(service.index(1751801727046000L, query))
                .expectErrorSatisfies(error -> assertEquals(1207,
                        ((PermissionColumnCriteriaLockedException) error).getCode()))
                .verify();

        Mockito.verifyNoInteractions(template);
    }
}
