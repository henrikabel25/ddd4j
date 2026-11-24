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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 备用路线的打样：不换编码器，只注册自定义写手，靠 Reactor 上下文把作用域带进编码 hints。
 * 定稿用的是更短的编码器路线（见 ColumnScopeSpikeTest）；这里留着，是为了万一请求属性取不到时
 * 有据可依，而不是临时再摸索一遍。
 */
@WebFluxTest(ColumnScopeSpikeController.class)
@Import({ColumnScopeSpikeController.class, ColumnScopeSpikeWriterRouteTest.WriterRouteConfiguration.class})
@DisplayName("打样：备用路线（自定义写手 + Reactor 上下文）同样走得通")
class ColumnScopeSpikeWriterRouteTest {

    @Autowired
    private WebTestClient client;

    @Configuration(proxyBeanMethods = false)
    static class WriterRouteConfiguration implements WebFluxConfigurer {

        static final ObjectMapper SPIKE_MAPPER = new ObjectMapper()
                .registerModule(new SimpleModule().setSerializerModifier(new ColumnScopeSpikeModifier()));

        @Bean
        ColumnScopeSpikeFilter columnScopeSpikeFilter() {
            return new ColumnScopeSpikeFilter();
        }

        @Bean
        SecurityWebFilterChain columnScopeSpikeWriterRouteSecurityChain(ServerHttpSecurity http) {
            return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                    .authorizeExchange(exchange -> exchange.anyExchange().permitAll())
                    .build();
        }

        @Override
        public void configureHttpMessageCodecs(ServerCodecConfigurer configurer) {
            configurer.customCodecs().writer(new ColumnScopeSpikeWriter(new ColumnScopeSpikeEncoder(SPIKE_MAPPER)));
        }
    }

    @Test
    @DisplayName("上下文里的作用域能经写手折进 hints，字段照样按运行时类屏蔽")
    void writerRouteAlsoReachesSerializer() throws Exception {
        ColumnScopeSpikeWriter.WRITE_INVOKED.set(false);
        ColumnScopeSpikeWriter.SCOPE_SEEN_FROM_CONTEXT.set(false);
        JsonNode customer = get("/spike/column-scope/plain").path("data").path("items").get(0);
        assertTrue(ColumnScopeSpikeWriter.WRITE_INVOKED.get(), "自定义写手应当被选中");
        assertTrue(ColumnScopeSpikeWriter.SCOPE_SEEN_FROM_CONTEXT.get(), "写手应当从上下文取到作用域");
        assertFalse(customer.has("customerPhone"), "customerPhone 应当被屏蔽");
        assertFalse(customer.path("items").get(0).has("skuSecret"), "skuSecret 应当被屏蔽");
    }

    private JsonNode get(String path) throws Exception {
        EntityExchangeResult<String> result =
                client.get().uri(path).exchange().expectBody(String.class).returnResult();
        assertEquals(HttpStatus.OK.value(), result.getStatus().value(), path + " 应返回 200");
        assertNotNull(result.getResponseBody(), path + " 应返回响应体");
        return WriterRouteConfiguration.SPIKE_MAPPER.readTree(result.getResponseBody());
    }
}
