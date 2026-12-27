package com.ddd4j.config;

import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.ConnectionFactoryOptions;
import io.r2dbc.spi.Option;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.r2dbc.R2dbcProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(WriteDbProperties.class)
public class ReadWriteDataSourceConfig {

    private final R2dbcProperties readProperties;

    private final WriteDbProperties writeProperties;

    @Bean
    public ConnectionFactory connectionFactory() {
        ConnectionFactory readFactory = create("read", readProperties.getUrl(),
                readProperties.getUsername(), readProperties.getPassword(), null, null);
        ConnectionFactory writeFactory = create("write", writeProperties.getUrl(),
                writeProperties.getUsername(), writeProperties.getPassword(),
                writeProperties.getInitialSize(), writeProperties.getMaxSize());
        return new RoutingConnectionFactory(readFactory, writeFactory);
    }

    private ConnectionFactory create(String name, String url, String username, String password,
                                     Integer initialSize, Integer maxSize) {
        if (!StringUtils.hasText(url)) {
            throw new IllegalStateException("missing " + (("read".equals(name))
                    ? "spring.r2dbc.url" : "app.write-db.url"));
        }
        ConnectionFactoryOptions.Builder builder = ConnectionFactoryOptions.parse(url).mutate();
        if (StringUtils.hasText(username)) {
            builder.option(ConnectionFactoryOptions.USER, username);
        }
        if (StringUtils.hasText(password)) {
            builder.option(ConnectionFactoryOptions.PASSWORD, password);
        }
        if (initialSize != null) {
            builder.option(Option.valueOf("initialSize"), initialSize);
        }
        if (maxSize != null) {
            builder.option(Option.valueOf("maxSize"), maxSize);
        }
        return ConnectionFactories.get(builder.build());
    }
}
