package org.example.onlinechat.bar;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.bar.mapper.BarFollowMapper;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;
import org.example.onlinechat.bar.pojo.vo.GetBarDetailVo;
import org.example.onlinechat.bar.service.BarFollowService;
import org.example.onlinechat.bar.service.BarService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.bar.mapper.BarBlacklistMapper;
import org.example.onlinechat.config.MybatisPlusConfig;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.service.BarPostService;
import org.example.onlinechat.post.service.PostListLikeService;
import org.example.onlinechat.search.service.SearchService;
import org.example.onlinechat.user.mapper.UserMapper;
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
    private static BarAccessService access;
    private static JdbcTemplate db;
    private static TransactionTemplate tx;
    private static BarFollowMapper mapper;
    private static BarFollowService follows;
    private static BarService bars;
    private static BarPostService barPosts;
    private static SearchService search;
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
        for (String table : List.of("user", "bar_blacklist", "bar", "bar_follow", "post")) {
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
        config.addMapper(BarBlacklistMapper.class);
        config.addMapper(BarFollowMapper.class);
        config.addMapper(UserMapper.class);
        config.addMapper(PostMapper.class);
        config.addMapper(PostLikeMapper.class);
        var session = new SqlSessionTemplate(bean.getObject());
        mapper = session.getMapper(BarFollowMapper.class);
        factory = new LettuceConnectionFactory("localhost", 6379);
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        String prefix = "test:barFollow:" + UUID.randomUUID() + ":";
        redis.setKeySerializer(new StringRedisSerializer() {
            @Override public byte[] serialize(String key) { return super.serialize(prefix + key); }
        });
        access = new BarAccessService(session.getMapper(BarBlacklistMapper.class), redis);
        follows = new BarFollowService(redis, mapper, access);
        var barMapper = session.getMapper(BarMapper.class);
        var users = session.getMapper(UserMapper.class);
        var posts = session.getMapper(PostMapper.class);
        var likes = new PostListLikeService(session.getMapper(PostLikeMapper.class));
        bars = new BarService(barMapper, follows, mapper, users, access);
        barPosts = new BarPostService(barMapper, posts, users, likes, access);
        search = new SearchService(posts, users, barMapper, likes);
    }

    @BeforeEach
    void reset() {
        db.update("DELETE FROM bar_blacklist");
        db.execute("TRUNCATE TABLE post");
        db.execute("TRUNCATE TABLE bar_follow");
        db.execute("TRUNCATE TABLE bar");
    }

    @AfterEach
    void clearKeys() {
        redis.delete("bar:blacklist:{1}:4");
        redis.delete(List.of("bar:followers:{1}", "bar:following:{3}", "bar:following:{4}", "bar:follow:ver:{1}"));
    }

    @AfterAll
    static void close() throws Exception {
        if (connection != null) connection.close();
        if (factory != null) factory.destroy();
    }

    @Test
    void blacklistFiltersBeforePaginationAndRestoresFollow() {
        tx.executeWithoutResult(s -> create());
        follows.setFollow(1, true, USER);
        db.update("INSERT INTO bar_blacklist(bar_id,user_id,status) VALUES(1,4,0)");
        assertThrows(BusinessException.class, () -> bars.getBarDetail(1, USER));
        assertTrue(redis.hasKey("bar:blacklist:{1}:4"));
        assertThrows(BusinessException.class, () -> follows.setFollow(1, true, USER));
        assertEquals(0, bars.discover(1, "hot", USER).getTotal());
        assertEquals(0, bars.discover(1, "latest", USER).getTotal());
        assertEquals(0, bars.following(1, USER).getTotal());
        assertEquals(0, search.getBarSearch("Test", 1, USER).getTotal());
        assertEquals(1, bars.discover(1, "hot", OWNER).getTotal());
        tx.executeWithoutResult(s -> {
            db.update("UPDATE bar_blacklist SET status=1 WHERE user_id=4");
            access.refreshAfterCommit(1, 4, false);
        });
        assertEquals(1, bars.following(1, USER).getTotal());
        assertNotNull(bars.getBarDetail(1, USER));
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
    void blockedBarRejectsNewFollowBeforeWritingRedisOrMysql() {
        db.update("INSERT INTO bar(bar_id,bar_name,create_id,status) VALUES(1,'blocked',3,0)");
        assertEquals(ErrorCode.BAR_NOT_FOUND, assertThrows(BusinessException.class,
                () -> tx.executeWithoutResult(s -> follows.setFollow(1, true, USER))).getErrorCode());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM bar_follow", Integer.class));
        assertFalse(redis.hasKey("bar:followers:{1}"));
        assertFalse(redis.hasKey("bar:following:{4}"));
        assertFalse(redis.hasKey("bar:follow:ver:{1}"));
    }

    @Test
    void blockedBarRejectsAccessAndPreservesFollowStateUntilRestored() {
        tx.executeWithoutResult(s -> create());
        tx.executeWithoutResult(s -> follows.setFollow(1, true, USER));
        db.update("UPDATE bar SET status=0 WHERE bar_id=1");
        for (LoginUser viewer : new LoginUser[]{null, OWNER, USER, new LoginUser(4, 1)}) {
            assertEquals(ErrorCode.BAR_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> bars.getBarDetail(1, viewer)).getErrorCode());
        }
        assertEquals(ErrorCode.BAR_NOT_FOUND, assertThrows(BusinessException.class,
                () -> barPosts.getBarPosts(1, 1, null)).getErrorCode());
        for (boolean follow : List.of(false, true)) {
            assertEquals(ErrorCode.BAR_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> tx.executeWithoutResult(s -> follows.setFollow(1, follow, USER))).getErrorCode());
        }
        assertEquals("1", redis.opsForHash().get("bar:follow:ver:{1}", "4"));
        assertTrue(redis.opsForSet().isMember("bar:following:{4}", "1"));
        assertTrue(redis.opsForSet().isMember("bar:followers:{1}", "4"));
        assertEquals(0, bars.counts(4).followedBarCount());
        assertEquals(0, bars.counts(3).createdBarCount());
        db.update("UPDATE bar SET status=1 WHERE bar_id=1");
        assertEquals(1, mapper.context(1, 4).version());
        assertTrue(bars.getBarDetail(1, USER).isFollowed());
        assertEquals(1, bars.counts(4).followedBarCount());
        assertEquals(1, bars.counts(3).createdBarCount());
    }

    @Test
    void blockedBarsAreExcludedBeforePaginationAndCounting() {
        for (int id = 1; id <= 22; id++) {
            db.update("INSERT INTO bar(bar_id,bar_name,create_id,create_time) VALUES(?,?,3,'2026-01-01')", id, "bar"+id);
            mapper.upsert(id, 3, 1, 1);
        }
        db.update("UPDATE bar SET status=0 WHERE bar_id=22");
        assertEquals(21, bars.counts(3).createdBarCount());
        assertEquals(21, bars.counts(3).followedBarCount());
        for (var first : List.of(bars.discover(1, "hot", null), bars.discover(1, "latest", null),
                bars.created(1, OWNER), bars.following(1, OWNER))) {
            assertEquals(21, first.getTotal());
            assertEquals(20, first.getRecords().size());
            assertFalse(first.getRecords().stream().anyMatch(b -> b.getBarId() == 22));
        }
        var results = search.getBarSearch("bar", 1, null);
        assertEquals(21, results.getTotal());
        assertEquals(20, results.getRecords().size());
        assertEquals(21, results.getRecords().getFirst().getBarId());
        assertEquals(1, search.getBarSearch("bar", 2, null).getRecords().getFirst().getBarId());
    }

    @Test
    void viewerFlagsPublicCountsAndCacheLoss() {
        tx.executeWithoutResult(s -> create());
        follows.setFollow(1, true, USER);
        clearKeys();
        db.update("""
            INSERT INTO post(bar_id,author_id,title,content,status,moderation_status)
            VALUES (1,3,'a','a',1,1),(1,3,'b','b',2,1),(1,3,'c','c',1,0)
            """);
        var guest = bars.getBarDetail(1, null);
        assertEquals("Test", guest.getBarName());
        assertEquals(2, guest.getFollowerCount());
        assertEquals(1, guest.getPostCount());
        var visiblePosts = barPosts.getBarPosts(1, 1, null);
        assertEquals(guest.getPostCount(), visiblePosts.getTotal());
        assertEquals("a", visiblePosts.getRecords().getFirst().getTitle());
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
    void discoveryRanksActiveFollowersThenPublicPostsAndIncludesEmptyBars() {
        db.update("""
            INSERT INTO bar(bar_id,bar_name,create_id,create_time) VALUES
            (1,'one',3,'2026-02-01'),(2,'two',4,'2026-01-01'),
            (3,'three',4,'2026-01-01'),(4,'empty',3,'2026-03-01')
            """);
        db.update("""
            INSERT INTO bar_follow(user_id,bar_id,status,version) VALUES
            (3,1,1,1),(4,1,1,1),(4,2,1,1),(4,3,1,1),(3,4,1,1),(4,4,0,2),(99,4,1,1)
            """);
        db.update("""
            INSERT INTO post(bar_id,author_id,title,content,status,moderation_status) VALUES
            (2,4,'a','a',1,1),(2,4,'b','b',1,1),(3,4,'c','c',1,1),
            (3,4,'hidden','d',2,1),(3,4,'blocked','e',1,0)
            """);
        var hot = bars.discover(1, "hot", null).getRecords();
        assertEquals(List.of(1, 2, 3, 4), hot.stream().map(GetBarDetailVo::getBarId).toList());
        assertEquals(2, hot.getFirst().getFollowerCount());
        assertEquals(1, hot.get(2).getPostCount());
        assertEquals(1, hot.getLast().getFollowerCount());
        assertEquals(0, hot.getLast().getPostCount());
        assertTrue(hot.stream().noneMatch(b -> b.isOwner() || b.isFollowed() || b.isCanFollow()));
        var latest = bars.discover(1, "latest", OWNER).getRecords();
        assertEquals(List.of(4, 1, 3, 2), latest.stream().map(GetBarDetailVo::getBarId).toList());
        assertTrue(latest.getFirst().isOwner());
        assertTrue(latest.getFirst().isFollowed());
        assertFalse(latest.getFirst().isCanFollow());
        assertTrue(latest.getLast().isCanFollow());
        assertFalse(latest.getLast().isFollowed());
        assertEquals(bars.getBarDetail(1, USER), bars.discover(1, "hot", USER).getRecords().getFirst());
    }

    @Test
    void discoveryValidatesParametersAndPaginatesTies() {
        assertEquals(ErrorCode.VALIDATION_FAILED, assertThrows(BusinessException.class,
                () -> bars.discover(0, "hot", null)).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_FAILED, assertThrows(BusinessException.class,
                () -> bars.discover(1, "unknown", null)).getErrorCode());
        assertEquals(0, bars.discover(1, "hot", null).getTotal());
        for (int id = 1; id <= 21; id++) {
            db.update("INSERT INTO bar(bar_id,bar_name,create_id,create_time) VALUES(?,?,3,'2026-01-01')", id, "bar"+id);
        }
        for (String sort : List.of("hot", "latest")) {
            var first = bars.discover(1, sort, null);
            assertEquals(21, first.getTotal());
            assertEquals(2, first.getPages());
            assertEquals(20, first.getRecords().size());
            assertEquals(21, first.getRecords().getFirst().getBarId());
            assertEquals(2, first.getRecords().getLast().getBarId());
            assertEquals(1, bars.discover(2, sort, null).getRecords().getFirst().getBarId());
            assertTrue(bars.discover(3, sort, null).getRecords().isEmpty());
        }
    }

    @Test
    void inactiveViewerCannotSeePrivateListsOrOperateOnPublicBars() {
        db.update("INSERT INTO bar(bar_name,create_id) VALUES('one',3)");
        mapper.upsert(1, 3, 1, 1);
        db.update("UPDATE user SET status=0 WHERE user_id=3");
        try {
            var guest = bars.getBarDetail(1, null);
            assertEquals(0, guest.getFollowerCount());
            assertEquals(guest, bars.getBarDetail(1, OWNER));
            assertEquals(guest, bars.discover(1, "hot", OWNER).getRecords().getFirst());
            assertTrue(bars.created(1, OWNER).getRecords().isEmpty());
            assertTrue(bars.following(1, OWNER).getRecords().isEmpty());
        } finally {
            db.update("UPDATE user SET status=1 WHERE user_id=3");
        }
    }

    private long selectCount() {
        return Long.parseLong(db.queryForMap("SHOW SESSION STATUS LIKE 'Com_select'").get("Value").toString());
    }

    @Test
    void queryCountIsIndependentOfPageLength() {
        for (int id = 1; id <= 21; id++) {
            db.update("INSERT INTO bar(bar_id,bar_name,create_id) VALUES(?,?,3)", id, "bar"+id);
            mapper.upsert(id, 3, 1, 1);
        }
        for (int page : List.of(1, 2)) {
            int size = page == 1 ? 20 : 1;
            long before = selectCount();
            assertEquals(size, bars.discover(page, "hot", OWNER).getRecords().size());
            assertEquals(6, selectCount() - before);
            before = selectCount();
            assertEquals(size, bars.discover(page, "latest", null).getRecords().size());
            assertEquals(4, selectCount() - before);
            before = selectCount();
            assertEquals(size, bars.created(page, OWNER).getRecords().size());
            assertEquals(6, selectCount() - before);
            before = selectCount();
            assertEquals(size, bars.following(page, OWNER).getRecords().size());
            assertEquals(6, selectCount() - before);
        }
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
