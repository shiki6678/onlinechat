package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.admin.mapper.ModerationLogMapper;
import org.example.onlinechat.auth.mapper.LoginMapper;
import org.springframework.session.FindByIndexNameSessionRepository;
import static org.mockito.Mockito.mock;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.service.PostService;
import org.example.onlinechat.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/** 两条连接不能共享临时表。仅显式启用时创建随机测试库，复制结构，不复制业务数据。 */
@EnabledIfSystemProperty(named = "verify.moderationConcurrency", matches = "true")
class ModerationConcurrencyTests {
    @EnableTransactionManagement
    static class Transactions {}

    @Test
    void concurrentRestoreAndDeletionRecheckTheLockedPost() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("test", new ClassPathResource("application.yml"))
                .forEach(env.getPropertySources()::addLast);
        String url = env.getRequiredProperty("spring.datasource.url");
        String username = env.getRequiredProperty("spring.datasource.username");
        String password = env.getProperty("spring.datasource.password", "");
        var setup = new JdbcTemplate(new DriverManagerDataSource(url, username, password));
        String schema = "test_moderation_" + UUID.randomUUID().toString().replace("-", "");
        setup.execute("CREATE DATABASE " + schema);
        try {
            for (String table : List.of("user", "bar", "post", "comment", "moderation_log")) {
                setup.execute("CREATE TABLE " + schema + "." + table + " LIKE " + table);
            }
            var isolated = new DriverManagerDataSource(url, username, password);
            isolated.setCatalog(schema);
            var db = new JdbcTemplate(isolated);
            assertEquals(schema, db.queryForObject("SELECT DATABASE()", String.class));
            db.update("INSERT INTO user(user_id,email,username,password,role) VALUES(1,'a@test.invalid','admin','x',1)");
            db.update("INSERT INTO bar(bar_id,bar_name,create_id) VALUES(7,'scope',2)");
            db.update("INSERT INTO post(post_id,bar_id,author_id,title,content) VALUES(12,7,2,'post','text')");
            exercise(isolated, db);
        } finally {
            setup.execute("DROP DATABASE " + schema);
        }
    }

    private void exercise(DriverManagerDataSource source, JdbcTemplate db) throws Exception {
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(new MybatisConfiguration());
        var sessions = new SqlSessionTemplate(factory.getObject());
        var manager = new DataSourceTransactionManager(source);
        try (var ctx = new AnnotationConfigApplicationContext()) {
            for (var type : List.of(UserMapper.class, BarMapper.class, PostMapper.class, CommentMapper.class,
                    PostLikeMapper.class, ModerationLogMapper.class, LoginMapper.class)) {
                sessions.getConfiguration().addMapper(type);
                ctx.getBeanFactory().registerSingleton(type.getSimpleName(), sessions.getMapper(type));
            }
            ctx.getBeanFactory().registerSingleton("access", mock(org.example.onlinechat.bar.service.BarAccessService.class));
            ctx.registerBean(DataSourceTransactionManager.class, () -> manager);
            ctx.registerBean(ObjectMapper.class, () -> new ObjectMapper());
            ctx.getBeanFactory().registerSingleton("devices", mock(FindByIndexNameSessionRepository.class));
            ctx.register(Transactions.class, UserModerationService.class, UserSessionService.class,
                    ModerationPermissionService.class, ModerationLogService.class,
                    PostModerationService.class, PostService.class);
            ctx.refresh();
            var manage = ctx.getBean(PostModerationService.class);
            var posts = ctx.getBean(PostService.class);
            var tx = new TransactionTemplate(manager);
            var admin = new LoginUser(1, 1);
            Runnable block = () -> manage.updateStatus(12, new ModerationStatusDto(0, null), admin);
            Runnable restore = () -> manage.updateStatus(12, new ModerationStatusDto(1, null), admin);
            race(tx, block, restore);
            assertEquals(1, db.queryForObject("SELECT moderation_status FROM post", Integer.class));
            race(tx, block, () -> assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> posts.deletePost(12, new LoginUser(2))).getErrorCode()));
            assertEquals(0, db.queryForObject("SELECT moderation_status FROM post", Integer.class));
            assertEquals(List.of(23, 24, 23), db.queryForList(
                    "SELECT action_type FROM moderation_log ORDER BY log_id", Integer.class));

            db.update("INSERT INTO user(user_id,email,username,password,role) VALUES(2,'b@test.invalid','member','x',0)");
            var login = ctx.getBean(LoginMapper.class);
            var accounts = ctx.getBean(UserModerationService.class);
            Runnable ban = () -> accounts.updateStatus(2, new ModerationStatusDto(0, null), admin);
            race(tx, ban, () -> tx.executeWithoutResult(s -> assertNull(login.lockActiveForLogin(2, 0))));
            accounts.updateStatus(2, new ModerationStatusDto(1, null), admin);
            race(tx, () -> assertEquals(2, login.lockActiveForLogin(2, 0)), ban);
            assertEquals(0, db.queryForObject("SELECT status FROM user WHERE user_id=2", Integer.class));
        }
    }

    private void race(TransactionTemplate tx, Runnable first, Runnable second) throws Exception {
        try (var pool = Executors.newSingleThreadExecutor()) {
            var started = new CountDownLatch(1);
            var waiting = tx.execute(status -> {
                first.run();
                var future = pool.submit(() -> {
                    started.countDown();
                    second.run();
                });
                assertTrue(assertDoesNotThrow(() -> started.await(5, TimeUnit.SECONDS)));
                assertThrows(TimeoutException.class, () -> future.get(250, TimeUnit.MILLISECONDS));
                return future;
            });
            waiting.get(10, TimeUnit.SECONDS);
        }
    }
}
