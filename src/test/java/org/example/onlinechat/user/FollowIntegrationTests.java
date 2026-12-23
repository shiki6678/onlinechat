package org.example.onlinechat.user;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.annotation.DbType;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.service.NotificationService;
import org.example.onlinechat.user.mapper.*;
import org.example.onlinechat.user.service.FollowService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "verify.follow", matches = "true")
class FollowIntegrationTests {
    static Connection connection;
    static LettuceConnectionFactory factory;
    static StringRedisTemplate redis;
    static JdbcTemplate db;
    static FollowMapper mapper;
    static FollowService service;
    static final LoginUser A = new LoginUser(3), B = new LoginUser(4);
    static final List<String> KEYS = List.of("following:{3}", "following:{4}", "followers:{3}",
            "followers:{4}", "follow:ver:{3}", "follow:ver:{4}");
    @BeforeAll
    static void setup() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("follow", new ClassPathResource("application.yml"))
                .forEach(env.getPropertySources()::addLast);
        connection = DriverManager.getConnection(env.getRequiredProperty("spring.datasource.url"),
                env.getRequiredProperty("spring.datasource.username"), env.getProperty("spring.datasource.password", ""));
        var source = new SingleConnectionDataSource(connection, true);
        db = new JdbcTemplate(source);
        for (String table : List.of("user", "user_follow", "notifications")) {
            db.execute("CREATE TEMPORARY TABLE follow_template LIKE " + table);
            db.execute("CREATE TEMPORARY TABLE " + table + " LIKE follow_template");
            db.execute("DROP TEMPORARY TABLE follow_template");
            assertTrue(db.queryForMap("SHOW CREATE TABLE " + table).get("Create Table").toString().contains("CREATE TEMPORARY TABLE"));
        }
        var config = new MybatisConfiguration(); config.setMapUnderscoreToCamelCase(true);
        var bean = new MybatisSqlSessionFactoryBean(); bean.setConfiguration(config); bean.setDataSource(source);
        var pagination = new MybatisPlusInterceptor(); pagination.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        bean.setPlugins(pagination); bean.afterPropertiesSet();
        config.addMapper(FollowMapper.class); config.addMapper(UserMapper.class);
        config.addMapper(NotificationMapper.class);
        var session = new SqlSessionTemplate(bean.getObject()); mapper = session.getMapper(FollowMapper.class);
        factory = new LettuceConnectionFactory("localhost", 6379); factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        String prefix = "test:follow:" + UUID.randomUUID() + ":";
        redis.setKeySerializer(new StringRedisSerializer() {
            @Override public byte[] serialize(String key) { return super.serialize(prefix + key); }
        });
        service = new FollowService(redis, mapper, session.getMapper(UserMapper.class),
                new TransactionTemplate(new DataSourceTransactionManager(source)),
                new NotificationService(session.getMapper(NotificationMapper.class)));
    }
    @BeforeEach void reset() {
        db.update("DELETE FROM notifications");
        redis.delete(KEYS); db.update("DELETE FROM user_follow"); db.update("DELETE FROM user");
        db.update("INSERT INTO user(user_id,email,username,password,avatar,status) VALUES(3,'a@example.invalid','A','test','',1),(4,'b@example.invalid','B','test','',1)");
    }
    @AfterEach void clean() { redis.delete(KEYS); }
    @AfterAll static void close() throws Exception {
        if (connection != null) connection.close();
        if (factory != null) factory.destroy();
    }

    private List<String> notificationKeys() {
        return db.queryForList("SELECT event_key FROM notifications ORDER BY notification_id", String.class);
    }

    @Test void notifiesOnlyOnNewFollowsAndPreservesReadState() {
        service.setFollow(4, 0, A);
        assertTrue(notificationKeys().isEmpty());
        service.setFollow(4, 1, A);
        assertEquals(List.of("FOLLOW:3:4:1"), notificationKeys());
        assertEquals(1, db.queryForObject("""
                SELECT COUNT(*) FROM notifications WHERE sender_id=3 AND receiver_id=4 AND type=4
                AND post_id IS NULL AND comment_id IS NULL AND root_id IS NULL AND is_read=0
                """, Integer.class));
        db.update("UPDATE notifications SET is_read=1, read_time=NOW(3)");
        var original = db.queryForMap("SELECT * FROM notifications");
        service.setFollow(4, 1, A);
        service.setFollow(4, 0, A);
        service.setFollow(4, 0, A);
        assertEquals(original, db.queryForMap("SELECT * FROM notifications"));
        service.setFollow(4, 1, A);
        service.setFollow(3, 1, B);
        assertEquals(List.of("FOLLOW:3:4:1", "FOLLOW:3:4:3", "FOLLOW:4:3:1"), notificationKeys());
    }

    @Test void lateFollowCannotNotifyAfterNewerCancellation() {
        mapper.upsert(3, 4, 0, 2);
        service.setFollow(4, 1, A);
        assertFalse(mapper.follows(3, 4));
        assertEquals(2L, db.queryForObject("SELECT version FROM user_follow", Long.class));
        assertTrue(notificationKeys().isEmpty());
    }

    @Test void newerVersionWithoutPersistedStatusChangeDoesNotNotifyAgain() {
        service.setFollow(4, 1, A);
        // 模拟版本 2 的取关只到达 Redis，版本 3 的重新关注先落库。
        redis.opsForSet().remove("following:{3}", "4");
        redis.opsForSet().remove("followers:{4}", "3");
        redis.opsForHash().put("follow:ver:{3}", "4", "2");
        service.setFollow(4, 1, A);
        assertTrue(mapper.follows(3, 4));
        assertEquals(3L, db.queryForObject("SELECT version FROM user_follow", Long.class));
        assertEquals(List.of("FOLLOW:3:4:1"), notificationKeys());
    }

    @Test void failedNotificationRollsBackFollowAndRetryUsesSameRedisVersion() {
        db.execute("ALTER TABLE notifications ADD CONSTRAINT chk_test_follow_failure CHECK (type <> 4)");
        try {
            var failure = assertThrows(DataAccessException.class, () -> service.setFollow(4, 1, A));
            assertTrue(failure.getMostSpecificCause().getMessage().contains("chk_test_follow_failure"),
                    failure::getMessage);
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM user_follow", Integer.class));
            assertTrue(notificationKeys().isEmpty());
            assertTrue(redis.opsForSet().isMember("following:{3}", "4"));
            assertTrue(redis.opsForSet().isMember("followers:{4}", "3"));
            assertEquals("1", redis.opsForHash().get("follow:ver:{3}", "4"));
        } finally {
            db.execute("ALTER TABLE notifications DROP CHECK chk_test_follow_failure");
        }
        service.setFollow(4, 1, A);
        service.setFollow(4, 1, A);
        assertTrue(mapper.follows(3, 4));
        assertEquals(1L, db.queryForObject("SELECT version FROM user_follow", Long.class));
        assertEquals(List.of("FOLLOW:3:4:1"), notificationKeys());
    }

    @Test void followUnfollowAndMutualFriends() {
        service.setFollow(4, 1, A); service.setFollow(4, 1, A);
        assertTrue(service.state(4, A).following());
        assertFalse(service.state(4, A).mutual());
        assertEquals(1, service.counts(3).followingCount());
        assertEquals(0, service.counts(3).friendCount());
        assertEquals(1, service.following(1, A).getTotal());
        assertEquals(0, service.followers(1, A).getTotal());
        assertEquals(1, service.followers(1, B).getTotal());
        assertEquals(3, service.followers(1, B).getRecords().getFirst().userId());
        assertEquals(1, service.counts(4).followerCount());
        assertEquals("1", redis.opsForHash().get("follow:ver:{3}", "4"));
        assertTrue(redis.opsForSet().isMember("followers:{4}", "3"));
        service.setFollow(3, 1, B);
        assertTrue(service.state(4, A).mutual());
        assertEquals(1, service.counts(3).followerCount());
        assertEquals(1, service.counts(3).friendCount());
        var friends = service.friends(1, A);
        assertEquals(1, friends.getTotal());
        assertEquals(4, friends.getRecords().getFirst().userId());
        service.setFollow(4, 0, A); service.setFollow(4, 0, A);
        assertFalse(service.state(4, A).following());
        assertEquals(0, service.friends(1, A).getTotal());
        assertEquals(0, service.counts(3).followingCount());
        assertEquals(0, service.counts(3).friendCount());
        assertFalse(redis.opsForSet().isMember("followers:{4}", "3"));
        assertEquals(0, service.followers(1, B).getTotal());
        assertEquals(1, service.followers(1, A).getTotal());
        assertEquals("2", redis.opsForHash().get("follow:ver:{3}", "4"));
        service.setFollow(4, 1, A);
        assertEquals(1, service.friends(1, A).getTotal());
        assertEquals(3L, db.queryForObject("SELECT version FROM user_follow WHERE user_id=3 AND target_user_id=4", Long.class));
    }
    @Test void cancellationBeforeFirstFollowPersistsNewerVersion() {
        mapper.upsert(3, 4, 0, 2);
        mapper.upsert(3, 4, 1, 1);
        mapper.upsert(3, 4, 1, 2);
        assertFalse(mapper.follows(3, 4));
        assertEquals(2L, db.queryForObject("SELECT version FROM user_follow", Long.class));
        mapper.upsert(3, 4, 1, 3);
        assertTrue(mapper.follows(3, 4));
        mapper.upsert(3, 4, 0, 2);
        assertTrue(mapper.follows(3, 4));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM user_follow", Integer.class));
    }
    @Test void duplicateRedisOperationCanRetryMissingDatabaseWrite() {
        service.setFollow(4, 1, A);
        db.update("DELETE FROM user_follow");
        service.setFollow(4, 1, A);
        assertTrue(mapper.follows(3, 4));
        assertEquals(1L, db.queryForObject("SELECT version FROM user_follow", Long.class));
        assertEquals(List.of("FOLLOW:3:4:1"), notificationKeys());
    }
    @Test void friendListFiltersStaleCacheAndDisabledUsers() {
        service.setFollow(4, 1, A); service.setFollow(3, 1, B);
        db.update("UPDATE user_follow SET status=0 WHERE user_id=4");
        assertEquals(0, service.friends(1, A).getTotal());
        assertEquals(1, service.counts(3).followingCount());
        assertEquals(0, service.counts(3).friendCount());
        db.update("UPDATE user_follow SET status=1"); db.update("UPDATE user SET status=0 WHERE user_id=4");
        assertEquals(0, service.followers(1, A).getTotal());
        assertEquals(0, service.counts(3).followerCount());
        assertEquals(0, service.friends(1, A).getTotal());
        assertEquals(0, service.following(1, A).getTotal());
        assertEquals(0, service.counts(3).followingCount());
        service.setFollow(4, 0, A);
        assertFalse(mapper.follows(3, 4));
    }
    @Test void invalidRequestsNeverTouchRedis() {
        assertThrows(BusinessException.class, () -> service.setFollow(4, 1, null));
        assertThrows(BusinessException.class, () -> service.setFollow(3, 1, A));
        assertThrows(BusinessException.class, () -> service.setFollow(4, 2, A));
        assertThrows(BusinessException.class, () -> service.setFollow(999, 1, A));
        assertThrows(BusinessException.class, () -> service.setFollow(999, 0, A));
        assertThrows(BusinessException.class, () -> service.friends(0, A));
        assertThrows(BusinessException.class, () -> service.following(0, A));
        assertThrows(BusinessException.class, () -> service.following(1, null));
        assertThrows(BusinessException.class, () -> service.followers(0, A));
        assertThrows(BusinessException.class, () -> service.followers(1, null));
        assertEquals(0L, redis.countExistingKeys(KEYS));
        assertFalse(service.state(3, A).canFollow());
    }
    @Test void realFriendPaginationUsesOnlyPublicFields() {
        for (int id = 10; id < 32; id++) {
            db.update("INSERT INTO user(user_id,email,username,password,status) VALUES(?,?,?,'test',1)", id, id + "@example.invalid", "friend" + id);
            mapper.upsert(3, id, 1, 1); mapper.upsert(id, 3, 1, 1);
            redis.opsForSet().add("following:{3}", Integer.toString(id));
            redis.opsForSet().add("followers:{3}", Integer.toString(id));
        }
        assertEquals(22, service.friends(1, A).getTotal());
        assertEquals(20, service.friends(1, A).getRecords().size());
        assertEquals(2, service.friends(2, A).getRecords().size());
        assertEquals(22, service.counts(3).followingCount());
        assertEquals(22, service.counts(3).friendCount());
        assertEquals(20, service.following(1, A).getRecords().size());
        assertEquals(2, service.following(2, A).getRecords().size());
        assertEquals(22, service.counts(3).followerCount());
        assertEquals(22, service.followers(1, A).getTotal());
        assertEquals(20, service.followers(1, A).getRecords().size());
        assertEquals(2, service.followers(2, A).getRecords().size());
        assertEquals(0, service.followers(3, A).getRecords().size());
        assertEquals(0, service.friends(3, A).getRecords().size());
    }
}
