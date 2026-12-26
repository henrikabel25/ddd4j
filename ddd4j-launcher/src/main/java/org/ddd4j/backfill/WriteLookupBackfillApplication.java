package org.ddd4j.backfill;

import com.ddd4j.application.service.dict.SysDictDomainFactoryImpl;
import com.ddd4j.application.service.dict.SysDictItemDomainFactoryImpl;
import com.ddd4j.config.ReadWriteDataSourceConfig;
import com.ddd4j.tool.WriteLookupIndexBackfillRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import org.springframework.data.r2dbc.repository.config.EnableR2dbcRepositories;

@SpringBootApplication(scanBasePackages = "com.ddd4j.infrastructure.persistence")
@EnableR2dbcRepositories(basePackages = "com.ddd4j.infrastructure.persistence.r2dbc")
@Import({ReadWriteDataSourceConfig.class, SysDictDomainFactoryImpl.class,
        SysDictItemDomainFactoryImpl.class, WriteLookupIndexBackfillRunner.class})
public class WriteLookupBackfillApplication {

    public static void main(String[] args) {
        SpringApplication.run(WriteLookupBackfillApplication.class, args);
    }
}
