package com.moham.cv_analyzer.db;

import com.moham.cv_analyzer.CvAnalyzerApplication;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;

class OrphanSchemaValidateFailureTest {

    @Test
    void hibernateValidateFailsOnNullableOwnerMismatch() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            FlywayTestSupport.seedLegacyUnownedSchema(postgres.getPostgresDatabase());
            FlywayTestSupport.flyway(postgres.getPostgresDatabase()).migrate();

            SpringApplication application = new SpringApplication(CvAnalyzerApplication.class);
            application.setWebApplicationType(WebApplicationType.NONE);
            Map<String, Object> properties = new HashMap<>();
            properties.put("spring.datasource.url",
                    "jdbc:postgresql://localhost:" + postgres.getPort() + "/postgres");
            properties.put("spring.datasource.username", "postgres");
            properties.put("spring.datasource.password", "postgres");
            properties.put("spring.datasource.driver-class-name", "org.postgresql.Driver");
            properties.put("spring.jpa.hibernate.ddl-auto", "validate");
            properties.put("spring.flyway.enabled", "true");
            properties.put("spring.flyway.baseline-on-migrate", "true");
            properties.put("spring.flyway.baseline-version", "1");
            properties.put("spring.flyway.validate-on-migrate", "true");
            properties.put("llm.api-key", "test-not-used");
            properties.put("spring.main.banner-mode", "off");
            application.setDefaultProperties(properties);

            assertThrows(BeanCreationException.class, application::run);
        }
    }
}
