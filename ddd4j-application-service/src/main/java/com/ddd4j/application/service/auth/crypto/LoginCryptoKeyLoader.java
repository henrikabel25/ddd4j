package com.ddd4j.application.service.auth.crypto;

import com.ddd4j.domain.auth.exception.LoginCryptoKidInvalidException;
import com.ddd4j.domain.auth.exception.LoginCryptoPrivateKeyInvalidException;
import com.ddd4j.domain.auth.exception.LoginCryptoPrivateKeyMissingException;
import com.ddd4j.domain.auth.exception.LoginCryptoPrivateKeyNotCrtException;
import com.ddd4j.domain.auth.exception.LoginCryptoPrivateKeyWeakException;
import com.ddd4j.domain.auth.exception.LoginCryptoPublicKeyDeriveFailedException;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

/**
 * Loads and validates the login crypto key material at startup.
 * Any problem fails the application boot with a typed domain exception keyed by ErrorCode.
 */
@Component
@RequiredArgsConstructor
public class LoginCryptoKeyLoader {

    private final LoginCryptoProperties properties;

    @Getter
    private RSAPrivateKey privateKey;

    @Getter
    private RSAPublicKey publicKey;

    @PostConstruct
    public void load() {
        String kid = properties.getKid();
        if (kid == null || kid.isBlank() || kid.length() > 64) {
            throw new LoginCryptoKidInvalidException();
        }
        String encoded = properties.getPrivateKey();
        if (encoded == null || encoded.isBlank()) {
            throw new LoginCryptoPrivateKeyMissingException();
        }
        RSAPrivateKey parsed;
        try {
            byte[] der = Base64.getDecoder().decode(encoded.replaceAll("\\s+", ""));
            parsed = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            throw new LoginCryptoPrivateKeyInvalidException();
        }
        if (parsed.getModulus().bitLength() < 2048) {
            throw new LoginCryptoPrivateKeyWeakException();
        }
        if (!(parsed instanceof RSAPrivateCrtKey crtKey)) {
            throw new LoginCryptoPrivateKeyNotCrtException();
        }
        RSAPublicKey derived;
        try {
            derived = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent()));
        } catch (Exception e) {
            throw new LoginCryptoPublicKeyDeriveFailedException();
        }
        privateKey = parsed;
        publicKey = derived;
    }
}
