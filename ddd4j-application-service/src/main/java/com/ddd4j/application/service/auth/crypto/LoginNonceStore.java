package com.ddd4j.application.service.auth.crypto;

import com.ddd4j.domain.auth.exception.LoginRequestInvalidException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;

@Component
@RequiredArgsConstructor
public class LoginNonceStore {

    private static final String KEY_PREFIX = "auth:login:nonce:";

    private final ReactiveRedisCacheHelper cacheHelper;

    private final LoginCryptoProperties properties;

    public Mono<Boolean> consume(String kid, String nonce) {
        return cacheHelper.setIfAbsent(KEY_PREFIX + kid + ":" + nonce, "1",
                        Duration.ofSeconds(properties.getNonceTtlSeconds()))
                .onErrorMap(e -> new LoginRequestInvalidException());
    }
}
