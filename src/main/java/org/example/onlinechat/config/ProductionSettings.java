package org.example.onlinechat.config;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.List;

/** 在提供服务前检查生产配置，只报告缺失的配置名。 */
@Component
@Profile("prod")
class ProductionSettings {
    ProductionSettings(Environment environment) {
        if (environment.matchesProfiles("dev")) {
            throw new IllegalStateException("不能同时启用 dev 和 prod");
        }
        for (String key : List.of("spring.datasource.url", "spring.datasource.username",
                "spring.datasource.password", "spring.data.redis.host", "spring.data.redis.password",
                "spring.mail.username", "spring.mail.password")) {
            if (environment.getRequiredProperty(key).isBlank()) {
                throw new IllegalStateException("生产环境缺少配置 " + key);
            }
        }
        if (!environment.getRequiredProperty("server.servlet.session.cookie.secure", Boolean.class)) {
            throw new IllegalStateException("生产环境必须启用 Secure Cookie");
        }
    }
}
