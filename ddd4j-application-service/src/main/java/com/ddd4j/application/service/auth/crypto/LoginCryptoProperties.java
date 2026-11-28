package com.ddd4j.application.service.auth.crypto;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "ddd4j.login-crypto")
@Data
public class LoginCryptoProperties {

    private String kid;

    private String privateKey;

    private long tsWindowSeconds = 120;

    private long nonceTtlSeconds = 120;
}
