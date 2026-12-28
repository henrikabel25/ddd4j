package com.ddd4j.application.service.auth.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class JwtTemplateTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Test
    void shouldRoundTripClaimsThroughJackson3Codec() {
        JwtTemplate template = template();
        String token = template.generateToken(Map.of("userId", 123L, "username", "tester"));

        Jws<Claims> parsed = template.parseToken(token);

        assertEquals(123L, parsed.getPayload().get("userId", Long.class));
        assertEquals("tester", parsed.getPayload().get("username", String.class));
        assertNotNull(parsed.getPayload().getIssuedAt());
        assertNotNull(parsed.getPayload().getExpiration());
    }

    private JwtTemplate template() {
        JwtSecret secret = new JwtSecret();
        secret.setKey((UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""));
        secret.setTtl(7);
        return new JwtTemplate(secret, JSON_MAPPER);
    }
}
