package com.ddd4j.application.service.auth.jwt;

import com.ddd4j.application.service.auth.AuthReactiveUserDetailsService;
import com.ddd4j.application.service.auth.SecurityProperties;
import com.ddd4j.application.service.auth.cache.UserDetailCacheService;
import com.ddd4j.domain.auth.AuthUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationConverter implements ServerAuthenticationConverter {

    private final JwtTemplate jwtTemplate;

    private final SecurityProperties securityProperties;

    private final UserDetailCacheService userDetailCacheService;

    private final AuthReactiveUserDetailsService authReactiveUserDetailsService;

    private final JwtSecret jwtSecret;

    private final PathPatternParser pathPatternParser = new PathPatternParser();

    @Override
    public Mono<Authentication> convert(ServerWebExchange exchange) {
        boolean isIgnored = securityProperties.getIgnorePaths().stream()
                .map(pathPatternParser::parse)
                .anyMatch(pattern -> pattern.matches(exchange.getRequest().getPath()));

        if (isIgnored) {
            return Mono.empty();
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        if (ObjectUtils.isEmpty(authHeader) || !authHeader.startsWith("Bearer ")) {
            return Mono.error(new BadCredentialsException("Missing or invalid Authorization header"));
        }

        String token = authHeader.substring(7).trim().replaceAll("\\s+", "");

        Jws<Claims> claims;
        try {
            claims = jwtTemplate.parseToken(token);
        } catch (JwtException | IllegalArgumentException e) {
            return Mono.error(new BadCredentialsException("Invalid or expired access token", e));
        }
        Claims payload = claims.getPayload();
        Long userId = payload.get("userId", Long.class);
        String username = payload.get("username", String.class);

        return userDetailCacheService.get(userId)
                .switchIfEmpty(loadAndCache(username, userId))
                .map(user -> new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    private Mono<AuthUser> loadAndCache(String username, Long userId) {
        return authReactiveUserDetailsService.findByUsername(username)
                .cast(AuthUser.class)
                .flatMap(user -> {
                    user.setPassword(null);
                    return userDetailCacheService.save(user, jwtSecret.getTtl()).then(Mono.just(user));
                })
                .switchIfEmpty(Mono.error(new BadCredentialsException("User not found: " + userId)));
    }
}
