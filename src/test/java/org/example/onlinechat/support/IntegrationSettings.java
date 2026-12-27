package org.example.onlinechat.support;

import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** 非 Spring 容器集成测试也使用 Boot 的配置加载顺序，包含 profile 和本地 .env。 */
public final class IntegrationSettings {
    private IntegrationSettings() {}

    public static StandardEnvironment load() {
        var env = new StandardEnvironment();
        ConfigDataEnvironmentPostProcessor.applyTo(env);
        if (env.matchesProfiles("prod")) {
            throw new IllegalStateException("请在开发环境中运行集成测试");
        }
        return env;
    }

    public static Connection mysql() throws SQLException {
        var env = load();
        var auth = new Properties();
        auth.setProperty("user", env.getRequiredProperty("spring.datasource.username"));
        auth.setProperty("password", env.getRequiredProperty("spring.datasource.password"));
        auth.setProperty("connectTimeout", "5000");
        auth.setProperty("socketTimeout", "10000");
        return DriverManager.getConnection(env.getRequiredProperty("spring.datasource.url"), auth);
    }

    public static LettuceConnectionFactory redis() {
        var env = load();
        var server = new RedisStandaloneConfiguration(env.getRequiredProperty("spring.data.redis.host"),
                env.getRequiredProperty("spring.data.redis.port", Integer.class));
        server.setDatabase(env.getRequiredProperty("spring.data.redis.database", Integer.class));
        String password = env.getProperty("spring.data.redis.password", "");
        if (!password.isEmpty()) server.setPassword(password);
        return new LettuceConnectionFactory(server);
    }
}
