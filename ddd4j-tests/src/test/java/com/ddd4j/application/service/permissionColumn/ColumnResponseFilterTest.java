package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ddd4j.domain.util.PageResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColumnResponseFilterTest {

    private ColumnScopeResolver columnScopeResolver;
    private ColumnResponseFilter filter;

    record DemoView(String username, String phone, String email) {
    }

    @BeforeEach
    void setUp() {
        columnScopeResolver = Mockito.mock(ColumnScopeResolver.class);
        filter = new ColumnResponseFilter(columnScopeResolver, new ObjectMapper());
    }

    private PageResponse<DemoView> demoPage() {
        return new PageResponse<>(List.of(new DemoView("zhangsan", "13800000000", "a@b.c")), 1, 1, 10);
    }

    @Test
    void allScopeShouldReturnOriginalItemsUntouched() {
        Mockito.when(columnScopeResolver.resolve(1L, "/sys/user/index")).thenReturn(Mono.just(ColumnScopeResult.all()));

        StepVerifier.create(filter.filterPage(1L, "/sys/user/index", demoPage()))
                .assertNext(result -> {
                    assertTrue(result.isAll());
                    assertTrue(result.getVisibleFields().isEmpty());
                    assertEquals(1, result.getItems().size());
                    assertEquals(1L, result.getTotal());
                    assertEquals(1, result.getPageNum());
                    assertEquals(10, result.getPageSize());
                    assertInstanceOf(DemoView.class, result.getItems().get(0));
                })
                .verifyComplete();
    }

    @Test
    void whitelistShouldStripInvisibleTopLevelFields() {
        Mockito.when(columnScopeResolver.resolve(1L, "/sys/user/index"))
                .thenReturn(Mono.just(ColumnScopeResult.of(Set.of("username", "phone"), Map.of("username", "用户名"))));

        StepVerifier.create(filter.filterPage(1L, "/sys/user/index", demoPage()))
                .assertNext(result -> {
                    assertFalse(result.isAll());
                    assertEquals(Set.of("username", "phone"), result.getVisibleFields());
                    assertEquals("用户名", result.getFieldLabels().get("username"));
                    Map<?, ?> item = assertInstanceOf(Map.class, result.getItems().get(0));
                    assertEquals(Set.of("username", "phone"), item.keySet());
                    assertEquals("zhangsan", item.get("username"));
                })
                .verifyComplete();
    }

    @Test
    void emptyWhitelistShouldProduceEmptyObjects() {
        Mockito.when(columnScopeResolver.resolve(1L, "/sys/user/index"))
                .thenReturn(Mono.just(ColumnScopeResult.of(Set.of(), Map.of())));

        StepVerifier.create(filter.filterPage(1L, "/sys/user/index", demoPage()))
                .assertNext(result -> {
                    assertFalse(result.isAll());
                    assertTrue(result.getVisibleFields().isEmpty());
                    Map<?, ?> item = assertInstanceOf(Map.class, result.getItems().get(0));
                    assertTrue(item.isEmpty());
                })
                .verifyComplete();
    }
}
