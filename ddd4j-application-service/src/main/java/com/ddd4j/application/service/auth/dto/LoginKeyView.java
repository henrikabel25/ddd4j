package com.ddd4j.application.service.auth.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class LoginKeyView implements Serializable {

    private String kid;

    private String alg;

    private String publicKey;

    private long serverTime;
}
