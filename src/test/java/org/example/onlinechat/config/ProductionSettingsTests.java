package org.example.onlinechat.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProductionSettingsTests {
    private StandardEnvironment load(String profile, Map<String, Object> variables) {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        env.getPropertySources().addFirst(new MapPropertySource("fixture", variables));
        if (profile != null) env.setActiveProfiles(profile.split(","));
        ConfigDataEnvironmentPostProcessor.applyTo(env);
        return env;
    }

    private Map<String, Object> settings() {
        return new HashMap<>(Map.of("DB_URL", "jdbc:mysql://mysql:3306/forum", "DB_USERNAME", "forum",
                "DB_PASSWORD", "fixture-db", "MAIL_USERNAME", "sender@example.invalid",
                "MAIL_PASSWORD", "fixture-mail", "REDIS_HOST", "cache", "REDIS_PASSWORD", "fixture-cache",
                "REDIS_PORT", "6381", "REDIS_DATABASE", "3"));
    }

    @Test
    void developmentUsesHttpAndExternalOverrides() {
        var env = load(null, settings());
        assertTrue(env.matchesProfiles("dev"));
        assertEquals("false", env.getProperty("server.servlet.session.cookie.secure"));
        assertEquals("jdbc:mysql://mysql:3306/forum", env.getProperty("spring.datasource.url"));
        assertEquals("6381", env.getProperty("spring.data.redis.port"));
        assertEquals("3", env.getProperty("spring.data.redis.database"));
        assertEquals("false", env.getProperty("spring.mail.properties.mail.debug"));
    }

    @Test
    void productionDoesNotLoadLocalCredentials() {
        var env = load("prod", settings());
        assertDoesNotThrow(() -> new ProductionSettings(env));
        assertFalse(env.getPropertySources().stream().anyMatch(source -> source.getName().contains(".env")));
        assertEquals("true", env.getProperty("server.servlet.session.cookie.secure"));
        assertEquals("true", env.getProperty("server.servlet.session.cookie.http-only"));
        assertEquals("never", env.getProperty("spring.web.error.include-stacktrace"));
        assertEquals("never", env.getProperty("spring.web.error.include-message"));
        assertEquals("false", env.getProperty("spring.mail.properties.mail.debug"));
        assertEquals("org.apache.ibatis.logging.nologging.NoLoggingImpl", env.getProperty("mybatis-plus.configuration.log-impl"));
        assertEquals("indexed", env.getProperty("spring.session.data.redis.repository-type"));
        assertEquals("immediate", env.getProperty("spring.session.data.redis.flush-mode"));
    }

    @Test
    void productionRejectsMissingOrEmptySecretsAndInsecureCookies() {
        for (String key : new String[]{"DB_PASSWORD", "REDIS_PASSWORD", "MAIL_PASSWORD"}) {
            var variables = settings();
            variables.remove(key);
            var missing = load("prod", variables);
            assertThrows(IllegalArgumentException.class, () -> new ProductionSettings(missing));
            variables.put(key, " ");
            var empty = load("prod", variables);
            assertThrows(IllegalStateException.class, () -> new ProductionSettings(empty));
        }
        var variables = settings();
        variables.put("server.servlet.session.cookie.secure", "false");
        assertThrows(IllegalStateException.class, () -> new ProductionSettings(load("prod", variables)));
        assertThrows(IllegalStateException.class, () -> new ProductionSettings(load("dev,prod", settings())));
    }
}
