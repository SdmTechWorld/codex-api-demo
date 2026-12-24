package com.sdmtechworld.ticketmanager.config;

import java.util.List;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.util.StringUtils;

@Configuration(proxyBeanMethods = false)
@Profile({"local", "compose"})
class DatabaseConfiguration {
    DatabaseConfiguration(Environment environment) {
        if (environment.acceptsProfiles(Profiles.of("local & compose"))) {
            throw new IllegalStateException("Select only one database profile: local or compose");
        }
        for (String name : List.of("POSTGRES_DB", "POSTGRES_USER", "POSTGRES_PASSWORD")) {
            if (!StringUtils.hasText(environment.getProperty(name))) {
                throw new IllegalStateException("Set " + name + " for the active database profile");
            }
        }
    }
}
