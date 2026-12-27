package com.ddd4j.config;

import com.ddd4j.domain.datasource.DataSourceRoute;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.r2dbc.R2dbcProperties;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReadWriteDbHealthChecker implements ApplicationRunner {

    private final DatabaseClient databaseClient;

    private final R2dbcProperties readProperties;

    private final WriteDbProperties writeProperties;

    @Override
    public void run(ApplicationArguments args) {
        String readDb = verify(DataSourceRoute.read(selectDatabase()), "read", readProperties.getUrl());
        String writeDb = verify(DataSourceRoute.write(selectDatabase()), "write", writeProperties.getUrl());
        if (readDb.equals(writeDb)) {
            throw new IllegalStateException("[DB-CHECK] read and write databases must be different: " + readDb);
        }
        log.info("[DB-CHECK] read select database() = {}", readDb);
        log.info("[DB-CHECK] write select database() = {}", writeDb);
        log.info("[DB-CHECK] split verified, read={} write={}", readDb, writeDb);
    }

    private Mono<String> selectDatabase() {
        return databaseClient.sql("select database()")
                .map((row, metadata) -> row.get(0, String.class))
                .one();
    }

    private String verify(Mono<String> check, String side, String url) {
        String expected = databaseName(url);
        String actual;
        try {
            actual = check.block();
        } catch (Exception e) {
            throw new IllegalStateException("[DB-CHECK] " + side + " database connection failed: "
                    + e.getMessage(), e);
        }
        if (actual == null || actual.isBlank()) {
            throw new IllegalStateException("[DB-CHECK] " + side + " select database() returned empty");
        }
        if (!actual.equals(expected)) {
            throw new IllegalStateException("[DB-CHECK] " + side + " select database() = " + actual
                    + " does not match configured " + expected);
        }
        return actual;
    }

    static String databaseName(String url) {
        if (url == null) {
            return "";
        }
        String withoutQuery = url;
        int queryIndex = withoutQuery.indexOf('?');
        if (queryIndex >= 0) {
            withoutQuery = withoutQuery.substring(0, queryIndex);
        }
        int slashIndex = withoutQuery.lastIndexOf('/');
        return slashIndex >= 0 ? withoutQuery.substring(slashIndex + 1) : "";
    }
}
