package org.example.onlinechat.notification.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "verify.mysql", matches = "true")
class NotificationMySqlTests {
    @Test
    void replayPreservesReadStateAndNewVersionsCreateNewNotifications() throws Exception {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
        var config = yaml.getObject();
        var env = new StandardEnvironment();
        try (var connection = DriverManager.getConnection(
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.url")),
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.username")),
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.password", "")))) {
            // 仅在当前连接创建同名临时表，所有 Mapper 和 JDBC 操作共享这条连接。
            var source = new SingleConnectionDataSource(connection, true);
            var jdbc = new JdbcTemplate(source);
            String ddl = Files.readString(Path.of("docs/sql/create-notification.sql"))
                    .replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE");
            assertTrue(ddl.startsWith("CREATE TEMPORARY TABLE"));
            jdbc.execute(ddl);
            assertTrue(jdbc.queryForMap("SHOW CREATE TABLE notifications").get("Create Table")
                    .toString().contains("CREATE TEMPORARY TABLE"));

            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(source);
            factory.setConfiguration(new MybatisConfiguration());
            var sessionFactory = factory.getObject();
            sessionFactory.getConfiguration().addMapper(NotificationMapper.class);
            var mapper = new SqlSessionTemplate(sessionFactory).getMapper(NotificationMapper.class);
            var service = new NotificationService(mapper);

            sendAll(service);
            assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE is_read=0 AND read_time IS NULL", Integer.class));
            jdbc.update("UPDATE notifications SET is_read=1, read_time=NOW(3), create_time='2026-01-01 00:00:00'");
            String query = "SELECT * FROM notifications ORDER BY notification_id";
            var before = jdbc.queryForList(query);
            sendAll(service);
            assertEquals(before, jdbc.queryForList(query));

            service.notifyPostLike(2, 1, 100, 3L);
            service.notifyUserFollow(3, 1, 3L);
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE is_read=0", Integer.class));

            var transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
            transaction.executeWithoutResult(status -> {
                service.notifyPostComment(2, 1, 100, 104);
                assertEquals(7, jdbc.queryForList(query).size());
                status.setRollbackOnly();
            });
            assertEquals(6, jdbc.queryForList(query).size());
        }
    }

    private void sendAll(NotificationService service) {
        service.notifyPostComment(2, 1, 100, 101);
        service.notifyCommentReply(3, 2, 100, 103, 101);
        service.notifyPostLike(2, 1, 100, 1L);
        service.notifyUserFollow(3, 1, 1L);
    }
}
