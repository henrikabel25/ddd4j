package com.ddd4j.application.service.auth.crypto;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.Locale;

/**
 * Loads and validates the login crypto key material at startup.
 * Any problem fails the application boot with an i18n message instead of a runtime surprise.
 */
@Component
@RequiredArgsConstructor
public class LoginCryptoKeyLoader {

    private final LoginCryptoProperties properties;

    private final MessageSource messageSource;

    @Getter
    private RSAPrivateKey privateKey;

    @Getter
    private RSAPublicKey publicKey;

    @PostConstruct
    public void load() {
        String kid = properties.getKid();
        if (kid == null || kid.isBlank() || kid.length() > 64) {
            throw fail("error.login.crypto.kid.invalid");
        }
        String encoded = properties.getPrivateKey();
        if (encoded == null || encoded.isBlank()) {
            throw fail("error.login.crypto.privateKey.missing");
        }
        RSAPrivateKey parsed;
        try {
            byte[] der = Base64.getDecoder().decode(encoded.replaceAll("\\s+", ""));
            parsed = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            throw fail("error.login.crypto.privateKey.invalid");
        }
        if (parsed.getModulus().bitLength() < 2048) {
            throw fail("error.login.crypto.privateKey.weak");
        }
        if (!(parsed instanceof RSAPrivateCrtKey crtKey)) {
            throw fail("error.login.crypto.privateKey.notCrt");
        }
        RSAPublicKey derived;
        try {
            derived = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent()));
        } catch (Exception e) {
            throw fail("error.login.crypto.publicKey.deriveFailed");
        }
        privateKey = parsed;
        publicKey = derived;
    }

    private IllegalStateException fail(String messageKey) {
        return new IllegalStateException(messageSource.getMessage(messageKey, null, Locale.getDefault()));
    }
}
