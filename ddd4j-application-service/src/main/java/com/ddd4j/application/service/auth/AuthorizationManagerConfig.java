package com.ddd4j.application.service.auth;

import com.ddd4j.application.service.menu.SysMenuQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.ReactiveAuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.server.authorization.AuthorizationContext;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.List;

@Component
@RequiredArgsConstructor
public class AuthorizationManagerConfig implements ReactiveAuthorizationManager<AuthorizationContext> {

    private final SysMenuQueryService sysMenuQueryService;

    private final SecurityProperties securityProperties;

    @Override
    public Mono<AuthorizationResult> authorize(Mono<Authentication> authenticationMono, AuthorizationContext context) {
        ServerWebExchange exchange = context.getExchange();
        String path = exchange.getRequest().getPath().value();

        List<String> ignorePaths = securityProperties.getIgnorePaths();
        for (String ignorePath : ignorePaths) {
            if (ignorePath.equals(path)) {
                return Mono.<AuthorizationResult>just(new AuthorizationDecision(true));
            }
        }

        List<String> tokenOnlyPaths = securityProperties.getTokenOnlyPaths();
        for (String tokenOnlyPath : tokenOnlyPaths) {
            if (tokenOnlyPath.equals(path)) {
                return Mono.<AuthorizationResult>just(new AuthorizationDecision(true));
            }
        }

        return sysMenuQueryService.queryByApi(path)
                .flatMap(menu -> {
                    if (menu == null || ObjectUtils.isEmpty(menu.getPermission())) {
                        return Mono.<AuthorizationResult>just(new AuthorizationDecision(false));
                    }

                    String requiredPermission = menu.getPermission();

                    return authenticationMono
                            .filter(Authentication::isAuthenticated)
                            .map(auth -> {
                                Collection<? extends GrantedAuthority> authorities = auth.getAuthorities();
                                for (GrantedAuthority authority : authorities) {
                                    if (authority.getAuthority().equals(requiredPermission)) {
                                        return (AuthorizationResult) new AuthorizationDecision(true);
                                    }
                                }
                                return (AuthorizationResult) new AuthorizationDecision(false);
                            });
                }).switchIfEmpty(Mono.<AuthorizationResult>fromSupplier(() -> new AuthorizationDecision(false)));
    }
}