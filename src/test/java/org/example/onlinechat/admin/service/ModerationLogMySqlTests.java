package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.admin.enums.ModerationActionType;
import org.example.onlinechat.admin.enums.OperatorRole;
import org.example.onlinechat.admin.mapper.ModerationLogMapper;
import org.example.onlinechat.admin.pojo.dto.ModerationLogDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "verify.mysql", matches = "true")
class ModerationLogMySqlTests {
    @EnableTransactionManagement
    static class TransactionConfig {}

    private Connection connection;
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate jdbc;
    private TransactionTemplate transaction;
    private ModerationLogService service;

    @BeforeEach
    void setUp() throws Exception {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        var config = yaml.getObject();
        var env = new StandardEnvironment();
        connection = DriverManager.getConnection(
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.url")),
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.username")),
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.password", "")));
        var source = new SingleConnectionDataSource(connection, true);
        jdbc = new JdbcTemplate(source);
        // 业务更新和日志共用同一连接。确认同名临时表覆盖正式表后才允许写入。
        for (String table : List.of("post", "moderation_log")) {
            jdbc.execute("CREATE TEMPORARY TABLE audit_template LIKE " + table);
            jdbc.execute("CREATE TEMPORARY TABLE " + table + " LIKE audit_template");
            jdbc.execute("DROP TEMPORARY TABLE audit_template");
            String ddl = jdbc.queryForMap("SHOW CREATE TABLE " + table).get("Create Table").toString();
            assertTrue(ddl.contains("CREATE TEMPORARY TABLE") && ddl.contains("ENGINE=InnoDB"));
        }
        jdbc.update("INSERT INTO post(post_id, bar_id, author_id, title, content) VALUES(151,7,4,'test','test')");

        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(new MybatisConfiguration());
        var sessions = factory.getObject();
        sessions.getConfiguration().addMapper(ModerationLogMapper.class);
        var mapper = new SqlSessionTemplate(sessions).getMapper(ModerationLogMapper.class);
        var manager = new DataSourceTransactionManager(source);
        transaction = new TransactionTemplate(manager);
        context = new AnnotationConfigApplicationContext();
        context.register(TransactionConfig.class);
        context.registerBean(DataSourceTransactionManager.class, () -> manager);
        context.registerBean(ModerationLogService.class, () -> new ModerationLogService(mapper, new ObjectMapper()));
        context.refresh();
        service = context.getBean(ModerationLogService.class);
    }

    @AfterEach
    void close() throws Exception {
        try {
            if (context != null) context.close();
        } finally {
            if (connection != null) connection.close();
        }
    }

    private ModerationLogDto blockLog() {
        return ModerationLogDto.builder().operatorId(3).operatorRole(OperatorRole.BAR_OWNER)
                .actionType(ModerationActionType.BLOCK_POST).targetId(151L).barId(7L)
                .beforeValue(Map.of("moderationStatus", 1)).afterValue(Map.of("moderationStatus", 0))
                .reason("测试屏蔽").build();
    }

    private void blockPost() {
        assertEquals(1, jdbc.update("UPDATE post SET moderation_status=0 WHERE post_id=151 AND moderation_status=1"));
    }

    private void assertState(int status, int logs) {
        assertEquals(status, jdbc.queryForObject("SELECT moderation_status FROM post WHERE post_id=151", Integer.class));
        assertEquals(logs, jdbc.queryForObject("SELECT COUNT(*) FROM moderation_log", Integer.class));
    }

    @Test
    void mandatoryRejectsCallsWithoutAnOuterTransaction() {
        assertThrows(IllegalTransactionStateException.class, () -> service.recordLog(blockLog()));
        assertState(1, 0);
    }

    @Test
    void businessAndJsonSnapshotsCommitTogether() {
        transaction.executeWithoutResult(tx -> {
            blockPost();
            service.recordLog(blockLog());
        });
        assertState(0, 1);
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM moderation_log
                WHERE operator_id=3 AND operator_role=1 AND target_type=3 AND target_id=151
                AND action_type=23 AND bar_id=7 AND reason='测试屏蔽' AND create_time IS NOT NULL
                AND JSON_EXTRACT(before_value, '$.moderationStatus')=1
                AND JSON_EXTRACT(after_value, '$.moderationStatus')=0
                """, Integer.class));
    }

    @Test
    void outerFailureRollsBackBothWrites() {
        var failure = new IllegalStateException("模拟后续业务失败");
        var thrown = assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(tx -> {
            blockPost();
            service.recordLog(blockLog());
            assertState(0, 1);
            throw failure;
        }));
        assertSame(failure, thrown);
        assertState(1, 0);
    }

    // 仅对临时表增加唯一键，确定性触发 MySQL INSERT 失败。
    private void prepareDuplicate() {
        jdbc.execute("ALTER TABLE moderation_log ADD UNIQUE KEY test_duplicate (target_id)");
        transaction.executeWithoutResult(tx -> service.recordLog(blockLog()));
        assertState(1, 1);
    }

    @Test
    void failedInsertRollsBackBusinessAndKeepsEarlierLog() {
        prepareDuplicate();
        assertThrows(DuplicateKeyException.class, () -> transaction.executeWithoutResult(tx -> {
            blockPost();
            service.recordLog(blockLog());
        }));
        assertState(1, 1);
    }

    @Test
    void caughtInsertFailureStillMarksOuterTransactionRollbackOnly() {
        prepareDuplicate();
        assertThrows(UnexpectedRollbackException.class, () -> transaction.executeWithoutResult(tx -> {
            blockPost();
            assertThrows(DuplicateKeyException.class, () -> service.recordLog(blockLog()));
            assertTrue(tx.isRollbackOnly());
        }));
        assertState(1, 1);
    }
}
