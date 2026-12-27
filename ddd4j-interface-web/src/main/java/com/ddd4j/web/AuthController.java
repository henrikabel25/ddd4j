package com.ddd4j.web;

import com.ddd4j.domain.datasource.Query;
import com.ddd4j.application.service.auth.AuthUserService;
import com.ddd4j.application.service.auth.crypto.LoginCryptoService;
import com.ddd4j.application.service.auth.dto.LoginEncryptedQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthUserService authUserService;

    private final LoginCryptoService loginCryptoService;

    @PostMapping("/login")
    @Query
    public Mono<ApiResponse> login(@RequestBody @Validated Mono<LoginEncryptedQuery> query) {
        return ApiResponse.validated(query,
                encrypted -> loginCryptoService.decryptAndValidate(encrypted)
                        .flatMap(authUserService::getToken));
    }

    @GetMapping("/login-key")
    @Query
    public Mono<ApiResponse> loginKey() {
        return Mono.just(ApiResponse.success(loginCryptoService.getLoginKeyView()));
    }

    @PostMapping("/logout")
    @Query
    public Mono<ApiResponse> logout() {
        return ApiResponse.ok(authUserService.clearCache());
    }

    @PostMapping("/user/info")
    @Query
    public Mono<ApiResponse> userInfo() {
        return ApiResponse.ok(authUserService.getUserInfo());
    }

    @PostMapping("/codes")
    @Query
    public Mono<ApiResponse> codes() {
        return ApiResponse.ok(authUserService.getUserPermissions());
    }
}
