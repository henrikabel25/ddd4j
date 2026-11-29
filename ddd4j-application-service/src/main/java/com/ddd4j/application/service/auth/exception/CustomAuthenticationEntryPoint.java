package com.ddd4j.application.service.auth.exception;

import com.ddd4j.domain.util.ApiResponse;
import com.ddd4j.domain.util.ErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class CustomAuthenticationEntryPoint implements ServerAuthenticationEntryPoint {

    private final MessageSource messageSource;

    private final ObjectMapper objectMapper;

    @Override
    public Mono<Void> commence(ServerWebExchange exchange, AuthenticationException ex) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        Locale locale = exchange.getRequest().getHeaders().getAcceptLanguageAsLocales().stream()
                .findFirst()
                .orElse(Locale.getDefault());
        String message = messageSource.getMessage(ErrorCode.AUTH_UNAUTHORIZED.getMessageKey(), null, locale);

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(
                    ApiResponse.error(ErrorCode.AUTH_UNAUTHORIZED.getCode(), message));
        } catch (JsonProcessingException e) {
            bytes = ("{\"code\":" + ErrorCode.AUTH_UNAUTHORIZED.getCode() + ",\"message\":\"\"}")
                    .getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
