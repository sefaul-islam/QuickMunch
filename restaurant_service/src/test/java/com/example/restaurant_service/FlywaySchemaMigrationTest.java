package com.example.restaurant_service;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:restaurant_flyway_val_db;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class FlywaySchemaMigrationTest {

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private Flyway flyway;

    @Test
    void flywayMigrationAppliesAndPassesHibernateValidation() {
        assertTrue(flyway.info().applied().length > 0);
    }
}
