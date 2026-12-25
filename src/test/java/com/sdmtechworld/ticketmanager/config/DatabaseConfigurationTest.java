package com.sdmtechworld.ticketmanager.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class DatabaseConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(DatabaseConfiguration.class)
            .withPropertyValues("POSTGRES_DB=sample", "POSTGRES_USER=sample_user",
                    "POSTGRES_PASSWORD=test-only");

    @ParameterizedTest
    @CsvSource({"local,localhost", "compose,db"})
    void resolvesDatasource(String profile, String host) {
        runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            assertThat(context).hasSingleBean(DatabaseConfiguration.class);
            var environment = context.getEnvironment();
            assertThat(environment.getProperty("spring.datasource.url"))
                    .isEqualTo("jdbc:postgresql://" + host + ":5432/sample");
            assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("sample_user");
            assertThat(environment.getProperty("spring.datasource.password")).isEqualTo("test-only");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"POSTGRES_DB", "POSTGRES_USER", "POSTGRES_PASSWORD"})
    void rejectsEmptySettings(String key) {
        runner.withPropertyValues("spring.profiles.active=local", key + "=").run(context ->
                assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("Set " + key + " for the active database profile"));
    }

    @Test
    void rejectsConflictingProfiles() {
        runner.withPropertyValues("spring.profiles.active=local,compose").run(context ->
                assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("Select only one database profile: local or compose"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"prod", "production", "compose", "default"})
    void disablesDocumentationOutsideLocalDevelopment(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            var environment = context.getEnvironment();
            assertThat(environment.getProperty("springdoc.api-docs.enabled")).isEqualTo("false");
            assertThat(environment.getProperty("springdoc.swagger-ui.enabled")).isEqualTo("false");
        });
    }
}
