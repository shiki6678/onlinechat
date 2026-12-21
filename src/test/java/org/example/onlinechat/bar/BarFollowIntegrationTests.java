package org.example.onlinechat.bar;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.bar.mapper.BarFollowMapper;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;
import org.example.onlinechat.bar.service.BarFollowService;
import org.example.onlinechat.bar.service.BarService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.config.MybatisPlusConfig;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "verify.barFollow", matches = "true")
class BarFollowIntegrationTests {
    private static Connection connection;
    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate redis;
    private static JdbcTemplate db;
    private static TransactionTemplate tx;
    private static BarFollowMapper mapper;
    private static BarFollowService follows;
    private static BarService bars;
    private static final LoginUser OWNER = new LoginUser(3), USER = new LoginUser(4);

    @BeforeAll
    static void setup() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("barFollow", new ClassPathResource("application.yml"))
                .forEach(env.getPropertySources()::addLast);
        connection = DriverManager.getConnection(env.getRequiredProperty("spring.datasource.url"),
                env.getRequiredProperty("spring.datasource.username"), env.getProperty("spring.datasource.password", ""));
        var source = new SingleConnectionDataSource(connection, true);
        db = new JdbcTemplate(source);
        tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        for (String table : List.of("user", "bar", "bar_follow", "post")) {
            db.execute("CREATE TEMPORARY TABLE bf_template LIKE " + table);
            db.execute("CREATE TEMPORARY TABLE " + table + " LIKE bf_template");
            db.execute("DROP TEMPORARY TABLE bf_template");
            assertTrue(db.queryForMap("SHOW CREATE TABLE " + table).get("Create Table").toString().contains("CREATE TEMPORARY TABLE"));
        }
        db.update("""
            INSERT INTO user(user_id,email,username,password,avatar,status)
            VALUES(3,'a@example.invalid','A','test','',1),(4,'b@example.invalid','B','test','',1)
            """);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        var bean = new MybatisSqlSessionFactoryBean();
        bean.setConfiguration(config);
        bean.setDataSource(source);
        bean.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
        bean.afterPropertiesSet();
        config.addMapper(BarMapper.class);
        config.addMapper(BarFollowMapper.class);
        var session = new SqlSessionTemplate(bean.getObject());
        mapper = session.getMapper(BarFollowMapper.class);
        factory = new LettuceConnectionFactory("localhost", 6379);
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        String prefix = "test:barFollow:" + UUID.randomUUID() + ":";
        redis.setKeySerializer(new StringRedisSerializer() {
            @Override public byte[] serialize(String key) { return super.serialize(prefix + key); }
        });
        follows = new BarFollowService(redis, mapper);
        bars = new BarService(session.getMapper(BarMapper.class), follows);
    }

    @BeforeEach
    void reset() {
        db.execute("TRUNCATE TABLE post");
        db.execute("TRUNCATE TABLE bar_follow");
        db.execute("TRUNCATE TABLE bar");
    }

    @AfterEach
    void clearKeys() {
        redis.delete(List.of("bar:followers:{1}", "bar:following:{3}", "bar:following:{4}", "bar:follow:ver:{1}"));
    }

    @AfterAll
    static void close() throws Exception {
        if (connection != null) connection.close();
        if (factory != null) factory.destroy();
    }

    private void create() {
        var dto = new CreateBarDto();
        dto.setBarName("Test");
        assertEquals(1, bars.createBar(dto, OWNER.userId()).getBarId());
    }

    @Test
    void ownerAndPermissions() {
        tx.executeWithoutResult(s -> create());
        assertEquals(1, mapper.context(1, 3).status());
        assertTrue(redis.opsForSet().isMember("bar:following:{3}", "1"));
        assertEquals(ErrorCode.NO_PERMISSION, assertThrows(BusinessException.class,
                () -> follows.setFollow(1, false, OWNER)).getErrorCode());
        assertEquals(ErrorCode.AUTH_REQUIRED, assertThrows(BusinessException.class,
                () -> follows.setFollow(1, true, null)).getErrorCode());
        assertEquals(ErrorCode.BAR_NOT_FOUND, assertThrows(BusinessException.class,
                () -> follows.setFollow(2, true, USER)).getErrorCode());
    }

    @Test
    void duplicatesColdCacheAndLateWrites() {
        tx.executeWithoutResult(s -> create());
        follows.setFollow(1, false, USER);
        assertEquals(0, mapper.context(1, 4).version());
        follows.setFollow(1, true, USER);
        follows.setFollow(1, true, USER);
        assertEquals(2L, redis.opsForSet().size("bar:followers:{1}"));
        assertEquals(1, mapper.context(1, 4).version());
        clearKeys();
        follows.setFollow(1, false, USER);
        follows.setFollow(1, false, USER);
        mapper.upsert(1, 4, 1, 1);
        assertEquals(0, mapper.context(1, 4).status());
        assertEquals(2, mapper.context(1, 4).version());
        assertFalse(redis.opsForSet().isMember("bar:following:{4}", "1"));
        follows.setFollow(1, true, USER);
        assertEquals("3", redis.opsForHash().get("bar:follow:ver:{1}", "4"));
        assertEquals(1, mapper.context(1, 4).status());
    }

    @Test
    void viewerFlagsPublicCountsAndCacheLoss() {
        tx.executeWithoutResult(s -> create());
        follows.setFollow(1, true, USER);
        clearKeys();
        db.update("""
            INSERT INTO post(bar_id,author_id,title,content,status)
            VALUES (1,3,'a','a',1),(1,3,'b','b',2),(1,3,'c','c',0)
            """);
        var guest = bars.getBarDetail(1, null);
        assertEquals("Test", guest.getBarName());
        assertEquals(2, guest.getFollowerCount());
        assertEquals(1, guest.getPostCount());
        assertFalse(guest.isOwner());
        assertFalse(guest.isFollowed());
        assertFalse(guest.isCanFollow());
        var owner = bars.getBarDetail(1, OWNER);
        assertTrue(owner.isOwner());
        assertTrue(owner.isFollowed());
        assertFalse(owner.isCanFollow());
        var member = bars.getBarDetail(1, USER);
        assertTrue(member.isFollowed());
        assertTrue(member.isCanFollow());
        assertFalse(member.isOwner());
        assertEquals(1, bars.following(1, USER).getRecords().getFirst().getPostCount());
        assertEquals(2, bars.created(1, OWNER).getRecords().getFirst().getFollowerCount());
        follows.setFollow(1, false, USER);
        assertFalse(bars.getBarDetail(1, USER).isFollowed());
        assertEquals(1, bars.getBarDetail(1, OWNER).getFollowerCount());
        assertEquals(0, bars.following(1, USER).getTotal());
        assertEquals(0, bars.counts(4).followedBarCount());
    }

    @Test
    void listsArePrivateAndOrderedWithStablePageBoundaries() {
        for (int id = 1; id <= 21; id++) {
            db.update("INSERT INTO bar(bar_id,bar_name,create_id,create_time) VALUES(?,?,3,'2026-01-01')", id, "bar"+id);
            mapper.upsert(id, 3, 1, 1);
        }
        db.update("UPDATE bar_follow SET update_time='2026-01-01'");
        db.update("UPDATE bar_follow SET update_time='2026-01-02' WHERE bar_id=1");
        mapper.upsert(99, 3, 1, 1);
        assertEquals(21, bars.counts(3).createdBarCount());
        assertEquals(21, bars.counts(3).followedBarCount());
        var first = bars.following(1, OWNER);
        assertEquals(21, first.getTotal());
        assertEquals(20, first.getRecords().size());
        assertEquals(1, first.getRecords().getFirst().getBarId());
        assertEquals(2, bars.following(2, OWNER).getRecords().getFirst().getBarId());
        assertEquals(21, bars.created(1, OWNER).getRecords().getFirst().getBarId());
        assertEquals(1, bars.created(2, OWNER).getRecords().getFirst().getBarId());
        assertTrue(bars.created(3, OWNER).getRecords().isEmpty());
        assertEquals(0, bars.created(1, USER).getTotal());
        assertEquals(0, bars.following(1, USER).getTotal());
        assertThrows(BusinessException.class, () -> bars.created(0, USER));
        assertThrows(BusinessException.class, () -> bars.following(1, null));
        assertThrows(BusinessException.class, () -> bars.getBarDetail(99, USER));
    }

    @Test
    void newBarRollbackCleansBothStores() {
        tx.executeWithoutResult(s -> {
            create();
            s.setRollbackOnly();
        });
        assertNull(mapper.context(1, 3));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM bar_follow", Integer.class));
        assertFalse(redis.hasKey("bar:followers:{1}"));
        assertFalse(redis.hasKey("bar:following:{3}"));
        assertFalse(redis.hasKey("bar:follow:ver:{1}"));
    }
}
