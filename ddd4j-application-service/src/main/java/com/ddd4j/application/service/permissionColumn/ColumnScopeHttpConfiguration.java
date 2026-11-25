package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.web.reactive.config.WebFluxConfigurer;

/**
 * 把 {@link ColumnScopeJsonEncoder} 换成全局 JSON 编码器（F3 / 序号 6）。
 * <p>必须走 {@code defaultCodecs().jackson2JsonEncoder(...)}：打样实测往 {@code getWriters()} 里 add 一个自定义
 * writer 不会被选中（默认 writer 排在前面，永远拿不到响应）。
 * <p>本类只注入 ObjectMapper，不产出任何 Jackson customizer——若把两件事放一起，
 * "构建 ObjectMapper 要收集 customizer" 和 "customizer 所在 bean 要 ObjectMapper" 会成环。
 */
@Configuration
@RequiredArgsConstructor
public class ColumnScopeHttpConfiguration implements WebFluxConfigurer {

    private final ObjectMapper objectMapper;

    @Override
    public void configureHttpMessageCodecs(ServerCodecConfigurer configurer) {
        configurer.defaultCodecs().jackson2JsonEncoder(new ColumnScopeJsonEncoder(objectMapper));
    }
}
