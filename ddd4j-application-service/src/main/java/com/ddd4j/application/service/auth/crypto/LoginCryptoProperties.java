package com.ddd4j.application.service.auth.crypto;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

@Component
@ConfigurationProperties(prefix = "ddd4j.login-crypto")
@Data
public class LoginCryptoProperties {

    private String kid;

    private String privateKey;

    private long tsWindowSeconds = 120;

    private long nonceTtlSeconds = 120;

    private RSAPrivateKey parsedPrivateKey;

    @PostConstruct
    public void validate() {
        if (kid == null || kid.isBlank() || kid.length() > 64) {
            throw new IllegalStateException("ddd4j.login-crypto.kid is missing or longer than 64 characters");
        }
        if (privateKey == null || privateKey.isBlank()) {
            throw new IllegalStateException("ddd4j.login-crypto.private-key is missing");
        }
        try {
            byte[] der = Base64.getDecoder().decode(privateKey.replaceAll("\\s+", ""));
            parsedPrivateKey = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("ddd4j.login-crypto.private-key is not a valid Base64 PKCS#8 RSA key");
        }
        if (parsedPrivateKey.getModulus().bitLength() < 2048) {
            throw new IllegalStateException("ddd4j.login-crypto.private-key must be RSA 2048 bits or larger");
        }
    }
}
