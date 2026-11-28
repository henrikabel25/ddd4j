package com.ddd4j.application.service.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

@Data
public class LoginEncryptedQuery implements Serializable {

    @NotBlank(message = "kid can not be null")
    private String kid;

    @NotBlank(message = "key can not be null")
    private String key;

    @NotBlank(message = "iv can not be null")
    private String iv;

    @NotBlank(message = "data can not be null")
    private String data;
}
