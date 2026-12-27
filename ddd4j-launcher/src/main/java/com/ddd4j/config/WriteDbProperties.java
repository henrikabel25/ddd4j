package com.ddd4j.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.write-db")
public class WriteDbProperties {

    private String url;

    private String username;

    private String password;

    private Integer initialSize;

    private Integer maxSize;
}
