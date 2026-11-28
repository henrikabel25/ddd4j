package com.ddd4j.application.service.auth.crypto;

import com.ddd4j.application.service.auth.dto.LoginEncryptedQuery;
import com.ddd4j.application.service.auth.dto.LoginUserQuery;
import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.auth.exception.LoginKeyNotFoundException;
import com.ddd4j.domain.auth.exception.LoginRequestInvalidException;
import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LoginCryptoServiceTest {

    private static final String KID = "unit-test-kid";

    private static final String NONCE = "abcdefABCDEF123456";

    private static final OAEPParameterSpec OAEP_SHA256 = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);

    private static KeyPair keyPair;

    private LoginCryptoProperties properties;

    private MessageSource messageSource;

    private LoginCryptoKeyLoader keyLoader;

    private LoginNonceStore nonceStore;

    private LoginCryptoService service;

    @BeforeAll
    static void generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keyPair = generator.generateKeyPair();
    }

    @BeforeEach
    void setUp() {
        messageSource = mock(MessageSource.class);
        when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        properties = new LoginCryptoProperties();
        properties.setKid(KID);
        properties.setPrivateKey(Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded()));
        properties.setTsWindowSeconds(120);
        properties.setNonceTtlSeconds(120);

        keyLoader = new LoginCryptoKeyLoader(properties, messageSource);
        keyLoader.load();

        nonceStore = mock(LoginNonceStore.class);
        when(nonceStore.consume(anyString(), anyString())).thenReturn(Mono.just(true));

        service = new LoginCryptoService(properties, keyLoader, nonceStore, new ObjectMapper());
    }

    @Test
    @DisplayName("合法信封应解出账号口令并消费 nonce")
    void shouldDecryptAndConsumeNonce() throws Exception {
        LoginEncryptedQuery query = envelope("zhangsan", "123456", System.currentTimeMillis(), NONCE);

        StepVerifier.create(service.decryptAndValidate(query))
                .expectNextMatches(user -> "zhangsan".equals(user.getUsername())
                        && "123456".equals(user.getPassword()))
                .verifyComplete();

        verify(nonceStore).consume(KID, NONCE);
    }

    @Test
    @DisplayName("kid 不匹配应返回 1003 且不消耗 nonce")
    void shouldRejectUnknownKid() throws Exception {
        LoginEncryptedQuery query = envelope("zhangsan", "123456", System.currentTimeMillis(), NONCE);
        query.setKid("other-kid");

        StepVerifier.create(service.decryptAndValidate(query))
                .expectErrorMatches(e -> e instanceof LoginKeyNotFoundException
                        && ((DomainException) e).getCode() == 1003)
                .verify();

        verifyNoInteractions(nonceStore);
    }

    @Test
    @DisplayName("篡改 data 应返回 1004")
    void shouldRejectTamperedData() throws Exception {
        LoginEncryptedQuery query = envelope("zhangsan", "123456", System.currentTimeMillis(), NONCE);
        byte[] raw = Base64.getDecoder().decode(query.getData());
        raw[3] ^= 0x01;
        query.setData(Base64.getEncoder().encodeToString(raw));

        expectInvalid(query);
    }

    @Test
    @DisplayName("RSA 密文长度非法应返回 1004")
    void shouldRejectTruncatedKey() throws Exception {
        LoginEncryptedQuery query = envelope("zhangsan", "123456", System.currentTimeMillis(), NONCE);
        query.setKey(Base64.getEncoder().encodeToString(new byte[100]));

        expectInvalid(query);
    }

    @Test
    @DisplayName("ts 超出窗口应返回 1004 且不消耗 nonce")
    void shouldRejectExpiredTimestamp() throws Exception {
        LoginEncryptedQuery query = envelope("zhangsan", "123456",
                System.currentTimeMillis() - 121_000, NONCE);

        expectInvalid(query);
        verifyNoInteractions(nonceStore);
    }

    @Test
    @DisplayName("nonce 已被使用应返回 1004")
    void shouldRejectReplayedNonce() throws Exception {
        when(nonceStore.consume(anyString(), anyString())).thenReturn(Mono.just(false));
        LoginEncryptedQuery query = envelope("zhangsan", "123456", System.currentTimeMillis(), NONCE);

        expectInvalid(query);
    }

    @Test
    @DisplayName("nonce 存储故障应返回 1004（fail-closed）")
    void shouldRejectWhenNonceStoreFails() throws Exception {
        when(nonceStore.consume(anyString(), anyString()))
                .thenReturn(Mono.error(new RuntimeException("redis down")));
        LoginEncryptedQuery query = envelope("zhangsan", "123456", System.currentTimeMillis(), NONCE);

        expectInvalid(query);
    }

    @Test
    @DisplayName("nonce 格式非法应返回 1004 且不消耗 nonce")
    void shouldRejectMalformedNonce() throws Exception {
        LoginEncryptedQuery query = envelope("zhangsan", "123456", System.currentTimeMillis(), "short");

        expectInvalid(query);
        verifyNoInteractions(nonceStore);
    }

    @Test
    @DisplayName("缺少 kid 的配置应启动失败，报错文案来自 i18n")
    void shouldFailFastOnBlankKid() {
        LoginCryptoProperties invalid = new LoginCryptoProperties();
        invalid.setKid("");
        invalid.setPrivateKey(properties.getPrivateKey());

        LoginCryptoKeyLoader loader = new LoginCryptoKeyLoader(invalid, messageSource);
        IllegalStateException e = assertThrows(IllegalStateException.class, loader::load);
        assertEquals("error.login.crypto.kid.invalid", e.getMessage());
    }

    @Test
    @DisplayName("非 PKCS#8 私钥配置应启动失败，报错文案来自 i18n")
    void shouldFailFastOnUnparseableKey() {
        LoginCryptoProperties invalid = new LoginCryptoProperties();
        invalid.setKid(KID);
        invalid.setPrivateKey("not-a-key");

        LoginCryptoKeyLoader loader = new LoginCryptoKeyLoader(invalid, messageSource);
        IllegalStateException e = assertThrows(IllegalStateException.class, loader::load);
        assertEquals("error.login.crypto.privateKey.invalid", e.getMessage());
    }

    @Test
    @DisplayName("nonce 存储：Redis 异常映射为 1004，key 与 TTL 符合约定")
    void nonceStoreShouldMapRedisFailureAndUseContractKey() {
        ReactiveRedisCacheHelper cacheHelper = mock(ReactiveRedisCacheHelper.class);
        when(cacheHelper.setIfAbsent(anyString(), anyString(), eq(Duration.ofSeconds(120))))
                .thenReturn(Mono.error(new RuntimeException("redis down")));
        LoginNonceStore store = new LoginNonceStore(cacheHelper, properties);

        StepVerifier.create(store.consume(KID, NONCE))
                .expectErrorMatches(e -> e instanceof LoginRequestInvalidException
                        && ((DomainException) e).getCode() == 1004)
                .verify();

        verify(cacheHelper).setIfAbsent("auth:login:nonce:" + KID + ":" + NONCE,
                "1", Duration.ofSeconds(120));
    }

    private void expectInvalid(LoginEncryptedQuery query) {
        StepVerifier.create(service.decryptAndValidate(query))
                .expectErrorMatches(e -> e instanceof LoginRequestInvalidException
                        && ((DomainException) e).getCode() == 1004)
                .verify();
    }

    private LoginEncryptedQuery envelope(String username, String password, long ts, String nonce)
            throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] aesKey = new byte[32];
        random.nextBytes(aesKey);
        byte[] iv = new byte[12];
        random.nextBytes(iv);

        String payload = "{\"username\":\"" + username + "\",\"password\":\"" + password
                + "\",\"ts\":" + ts + ",\"nonce\":\"" + nonce + "\"}";

        Cipher gcm = Cipher.getInstance("AES/GCM/NoPadding");
        gcm.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, iv));
        byte[] sealed = gcm.doFinal(payload.getBytes(StandardCharsets.UTF_8));

        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        rsa.init(Cipher.ENCRYPT_MODE, keyPair.getPublic(), OAEP_SHA256);
        byte[] wrappedKey = rsa.doFinal(aesKey);

        LoginEncryptedQuery query = new LoginEncryptedQuery();
        query.setKid(KID);
        query.setKey(Base64.getEncoder().encodeToString(wrappedKey));
        query.setIv(Base64.getEncoder().encodeToString(iv));
        query.setData(Base64.getEncoder().encodeToString(sealed));
        return query;
    }
}
