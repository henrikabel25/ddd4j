package com.ddd4j.spikes.columnscope;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.config.WebFluxConfigurer;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务表序号 0 的打样：证明"全局序列化层 + 每请求作用域"这条路在 WebFlux 里走得通。
 * 三条硬结论，任一条不成立就得回去重写开发文档 F3：
 * ① 能按值的运行时类屏蔽字段（含集合与嵌套对象里的同类实例）；
 * ② 同一个 mapper 被内部 convertValue / writeValueAsString 复用时不被误伤；
 * ③ 过滤器算出的作用域能在响应编码处取到。
 */
@WebFluxTest(ColumnScopeSpikeController.class)
@Import({ColumnScopeSpikeController.class, ColumnScopeSpikeTest.SpikeHttpConfiguration.class})
@DisplayName("打样：列权限字段屏蔽挂在全局序列化层")
class ColumnScopeSpikeTest {

    private static final List<String> PATHS_WITH_SCOPE =
            List.of("/spike/column-scope/plain", "/spike/column-scope/mono");

    @Autowired
    private WebTestClient client;

    @Configuration(proxyBeanMethods = false)
    static class SpikeHttpConfiguration implements WebFluxConfigurer {

        static final ObjectMapper SPIKE_MAPPER = new ObjectMapper()
                .registerModule(new SimpleModule().setSerializerModifier(new ColumnScopeSpikeModifier()));

        @Bean
        ColumnScopeSpikeFilter columnScopeSpikeFilter() {
            return new ColumnScopeSpikeFilter();
        }

        @Bean
        SecurityWebFilterChain columnScopeSpikeSecurityChain(ServerHttpSecurity http) {
            return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                    .authorizeExchange(exchange -> exchange.anyExchange().permitAll())
                    .build();
        }

        @Override
        public void configureHttpMessageCodecs(ServerCodecConfigurer configurer) {
            configurer.defaultCodecs().jackson2JsonEncoder(new ColumnScopeSpikeEncoder(SPIKE_MAPPER));
        }
    }

    @Test
    @DisplayName("① 屏蔽只认运行时类：根对象、集合元素、嵌套对象各自按自己的类判定")
    void hidesFieldsByRuntimeClass() throws Exception {
        for (String path : PATHS_WITH_SCOPE) {
            JsonNode body = get(path);
            JsonNode items = body.path("data").path("items");
            assertEquals(path.endsWith("/mono") ? 1 : 2, items.size(), path + " 的分页条数不该受影响");
            JsonNode customer = items.get(0);
            assertEquals("张三", customer.path("customerName").asText(), path);
            assertFalse(customer.has("customerPhone"), path + " 的 customerPhone 应当被屏蔽");
            JsonNode item = customer.path("items").path(0);
            assertEquals("SKU-1", item.path("skuCode").asText(), path);
            assertFalse(item.has("skuSecret"), path + " 的 skuSecret 应当被屏蔽");
            assertTrue(customer.path("address").has("city"), path + " 的 address.city 不该受影响");
            assertTrue(customer.path("address").has("secretNote"), path + " 的 address.secretNote 不该受影响");
            for (JsonNode element : items) {
                assertFalse(element.has("customerPhone"), path + " 的每个元素都要屏蔽");
            }
            assertEquals(0, body.path("code").asInt(), path + " 的外层 ApiResponse 结构不该受影响");
            assertTrue(body.path("data").has("total"), path + " 的分页字段不该受影响");
        }
    }

    @Test
    @DisplayName("① 附带：作用域里的类不在本次返回体里时，一个字段都不该少")
    void keepsEverythingWhenClassNotInPayload() throws Exception {
        JsonNode customer = get("/spike/column-scope/other-class").path("data");
        assertTrue(customer.has("customerPhone"), "类名不匹配时不该屏蔽");
        assertTrue(customer.path("items").path(0).has("skuSecret"), "类名不匹配时不该屏蔽");
    }

    @Test
    @DisplayName("② 同一个 mapper 走内部转换时拿不到作用域，字段必须原样保留")
    void leavesInternalConversionUntouched() throws Exception {
        ObjectMapper mapper = SpikeHttpConfiguration.SPIKE_MAPPER;
        ColumnScopeSpikeFixtures.SpikeCustomer customer = ColumnScopeSpikeFixtures.customer();
        assertTrue(mapper.writeValueAsString(customer).contains("13800000000"), "writeValueAsString 不该被屏蔽");
        JsonNode converted = mapper.convertValue(customer, JsonNode.class);
        assertTrue(converted.has("customerPhone"), "convertValue 不该被屏蔽");
        assertTrue(converted.path("items").path(0).has("skuSecret"), "convertValue 不该被屏蔽");
        assertEquals("13800000000", mapper.readValue(mapper.writeValueAsString(customer),
                ColumnScopeSpikeFixtures.SpikeCustomer.class).customerPhone());
    }

    @Test
    @DisplayName("③ 过滤器算出的作用域，编码器能从请求属性里拿到并交给 Jackson")
    void readsRequestScopedContextAtEncodingTime() throws Exception {
        ColumnScopeSpikeFilter.SCOPE_RESOLVED.set(false);
        ColumnScopeSpikeEncoder.SCOPE_FOUND_IN_REQUEST_ATTRIBUTES.set(false);
        ColumnScopeSpikeEncoder.ENCODER_INVOKED.set(false);
        ColumnScopeSpikeEncoder.SCOPE_REACHED_JACKSON.set(false);
        JsonNode customer = get("/spike/column-scope/plain").path("data").path("items").path(0);
        assertTrue(ColumnScopeSpikeFilter.SCOPE_RESOLVED.get(), "过滤器应当命中");
        assertTrue(ColumnScopeSpikeEncoder.SCOPE_FOUND_IN_REQUEST_ATTRIBUTES.get(),
                "编码器应当能从请求属性里取到作用域");
        assertTrue(ColumnScopeSpikeEncoder.ENCODER_INVOKED.get(), "自定义编码器应当被调用");
        assertTrue(ColumnScopeSpikeEncoder.SCOPE_REACHED_JACKSON.get(), "作用域应当走到 Jackson");
        assertFalse(customer.has("customerPhone"), "customerPhone 未被屏蔽，说明作用域没走到序列化");
    }

    private JsonNode get(String path) throws Exception {
        EntityExchangeResult<String> result =
                client.get().uri(path).exchange().expectBody(String.class).returnResult();
        assertEquals(HttpStatus.OK.value(), result.getStatus().value(), path + " 应返回 200");
        assertNotNull(result.getResponseBody(), path + " 应返回响应体");
        return SpikeHttpConfiguration.SPIKE_MAPPER.readTree(result.getResponseBody());
    }
}
