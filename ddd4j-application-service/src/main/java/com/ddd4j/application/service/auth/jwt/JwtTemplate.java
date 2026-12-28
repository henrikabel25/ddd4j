package com.ddd4j.application.service.auth.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.AbstractDeserializer;
import io.jsonwebtoken.io.AbstractSerializer;
import io.jsonwebtoken.security.Keys;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.OutputStream;
import java.io.Reader;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Map;

@Configuration
public class JwtTemplate {

    private final String SECRET_KEY;

    private final Integer TTL;

    private final Json3ClaimsSerializer serializer;

    private final Json3ClaimsDeserializer deserializer;

    public JwtTemplate(JwtSecret jwtSecret, JsonMapper jsonMapper) {
        this.SECRET_KEY = jwtSecret.getKey();
        this.TTL = jwtSecret.getTtl();
        JsonMapper jwtJsonMapper = jsonMapper.rebuild()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
        this.serializer = new Json3ClaimsSerializer(jwtJsonMapper);
        this.deserializer = new Json3ClaimsDeserializer(jwtJsonMapper);
    }

    public String generateToken(Map<String, Object> map) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expirationDateTime = now.plusDays(TTL);
        return Jwts.builder()
                .json(serializer)
                .claims(map)
                .issuedAt(Date.from(now.atZone(ZoneId.systemDefault()).toInstant()))
                .expiration(Date.from(expirationDateTime.atZone(ZoneId.systemDefault()).toInstant()))
                .signWith(Keys.hmacShaKeyFor(SECRET_KEY.getBytes()), Jwts.SIG.HS256)
                .compact();
    }

    public Jws<Claims> parseToken(String token) {
        return Jwts.parser()
                .json(deserializer)
                .verifyWith(Keys.hmacShaKeyFor(SECRET_KEY.getBytes()))
                .build()
                .parseSignedClaims(token);
    }

    private static final class Json3ClaimsSerializer extends AbstractSerializer<Map<String, ?>> {

        private final JsonMapper jsonMapper;

        private Json3ClaimsSerializer(JsonMapper jsonMapper) {
            this.jsonMapper = jsonMapper;
        }

        @Override
        protected void doSerialize(Map<String, ?> claims, OutputStream out) throws Exception {
            out.write(jsonMapper.writeValueAsBytes(claims));
        }
    }

    private static final class Json3ClaimsDeserializer extends AbstractDeserializer<Map<String, ?>> {

        private static final TypeReference<Map<String, Object>> CLAIMS_TYPE = new TypeReference<>() {
        };

        private final JsonMapper jsonMapper;

        private Json3ClaimsDeserializer(JsonMapper jsonMapper) {
            this.jsonMapper = jsonMapper;
        }

        @Override
        protected Map<String, ?> doDeserialize(Reader reader) {
            return jsonMapper.readValue(reader, CLAIMS_TYPE);
        }
    }
}
