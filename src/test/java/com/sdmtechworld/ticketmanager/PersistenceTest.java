package com.sdmtechworld.ticketmanager;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:probe")
@ActiveProfiles("test")
class PersistenceTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class Database {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17.12-alpine");
        }
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void migrationsRunOnceAndJpaReadsPersistedData(@Autowired Flyway flyway) {
        assertThat(entityManager.createNativeQuery("select id from persistence_probe")
                .getSingleResult()).isEqualTo(42);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(entityManager.createNativeQuery("select id from persistence_probe")
                .getSingleResult()).isEqualTo(42);
    }
}
