package com.ddd4j.application.service.auth.crypto;

import com.ddd4j.application.service.auth.dto.LoginEncryptedQuery;
import com.ddd4j.application.service.auth.dto.LoginKeyView;
import com.ddd4j.application.service.auth.dto.LoginUserQuery;
import com.ddd4j.domain.auth.exception.LoginKeyNotFoundException;
import com.ddd4j.domain.auth.exception.LoginRequestInvalidException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class LoginCryptoService {

    private static final String ALG = "RSA-OAEP-256+AES-256-GCM";

    private static final Pattern NONCE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    private static final OAEPParameterSpec OAEP_SHA256 = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);

    private final LoginCryptoProperties properties;

    private final LoginNonceStore nonceStore;

    private final ObjectMapper objectMapper;

    private RSAPublicKey publicKey;

    @PostConstruct
    void init() {
        if (!(properties.getParsedPrivateKey() instanceof RSAPrivateCrtKey)) {
            throw new IllegalStateException("ddd4j.login-crypto.private-key must be an RSA CRT key");
        }
        RSAPrivateCrtKey crtKey = (RSAPrivateCrtKey) properties.getParsedPrivateKey();
        try {
            publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent()));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to derive the RSA public key from ddd4j.login-crypto.private-key");
        }
    }

    public LoginKeyView getLoginKeyView() {
        LoginKeyView view = new LoginKeyView();
        view.setKid(properties.getKid());
        view.setAlg(ALG);
        view.setPublicKey(Base64.getEncoder().encodeToString(publicKey.getEncoded()));
        view.setServerTime(System.currentTimeMillis());
        return view;
    }

    public Mono<LoginUserQuery> decryptAndValidate(LoginEncryptedQuery query) {
        if (!properties.getKid().equals(query.getKid())) {
            return Mono.error(new LoginKeyNotFoundException());
        }
        InnerLogin inner;
        try {
            inner = decrypt(query);
        } catch (LoginRequestInvalidException e) {
            return Mono.error(e);
        }
        if (Math.abs(System.currentTimeMillis() - inner.ts()) > properties.getTsWindowSeconds() * 1000) {
            return Mono.error(new LoginRequestInvalidException());
        }
        return nonceStore.consume(query.getKid(), inner.nonce())
                .onErrorMap(e -> e instanceof LoginRequestInvalidException
                        ? e : new LoginRequestInvalidException())
                .flatMap(firstUse -> {
                    if (!Boolean.TRUE.equals(firstUse)) {
                        return Mono.error(new LoginRequestInvalidException());
                    }
                    LoginUserQuery loginUserQuery = new LoginUserQuery();
                    loginUserQuery.setUsername(inner.username());
                    loginUserQuery.setPassword(inner.password());
                    return Mono.just(loginUserQuery);
                });
    }

    private InnerLogin decrypt(LoginEncryptedQuery query) {
        try {
            if (query.getKey().length() > 1024
                    || query.getIv().length() != 16
                    || query.getData().length() > 16384) {
                throw new LoginRequestInvalidException();
            }
            byte[] wrappedKey = Base64.getDecoder().decode(query.getKey());
            byte[] iv = Base64.getDecoder().decode(query.getIv());
            byte[] data = Base64.getDecoder().decode(query.getData());
            if (wrappedKey.length != 256 || iv.length != 12 || data.length < 17 || data.length > 4112) {
                throw new LoginRequestInvalidException();
            }
            Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            rsa.init(Cipher.DECRYPT_MODE, properties.getParsedPrivateKey(), OAEP_SHA256);
            byte[] aesKey = rsa.doFinal(wrappedKey);
            if (aesKey.length != 32) {
                throw new LoginRequestInvalidException();
            }
            Cipher gcm = Cipher.getInstance("AES/GCM/NoPadding");
            gcm.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, iv));
            byte[] plain = gcm.doFinal(data);
            if (plain.length == 0 || plain.length > 4096) {
                throw new LoginRequestInvalidException();
            }
            JsonNode node = objectMapper.readTree(plain);
            String username = text(node, "username");
            String password = text(node, "password");
            String nonce = text(node, "nonce");
            JsonNode ts = node.get("ts");
            if (username == null || username.isEmpty() || username.length() > 64
                    || password == null || password.isEmpty() || password.length() > 128
                    || nonce == null || !NONCE_PATTERN.matcher(nonce).matches()
                    || ts == null || !ts.isNumber() || !ts.canConvertToLong()) {
                throw new LoginRequestInvalidException();
            }
            return new InnerLogin(username, password, ts.asLong(), nonce);
        } catch (LoginRequestInvalidException e) {
            throw e;
        } catch (Exception e) {
            throw new LoginRequestInvalidException();
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText() : null;
    }

    private record InnerLogin(String username, String password, long ts, String nonce) {
    }
}
