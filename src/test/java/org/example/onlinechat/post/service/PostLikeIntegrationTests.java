package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.bar.mapper.BarBlacklistMapper;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.service.NotificationInboxService;
import org.example.onlinechat.notification.service.NotificationService;
import org.example.onlinechat.search.service.SearchService;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 仅使用单连接临时表和带随机前缀的 Redis 键，不向业务表写入数据。 */
@EnabledIfSystemProperty(named = "verify.likes", matches = "true")
class PostLikeIntegrationTests {
    private static final LoginUser USER = new LoginUser(3);
    private static final List<String> KEYS = List.of("like:users:{12}", "like:count:{12}", "like:ver:{12}",
            "like:posts:{3}", "like:posts:{4}");
    private static Connection connection;
    private static JdbcTemplate db;
    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate redis;
    private static BarAccessService access;
    private static PostLikeService service;
    private static PostService posts;
    private static SqlSessionTemplate session;
    private static UserLikedPostService likedPosts;

    @BeforeAll
    static void start() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("test", new ClassPathResource("application.yml"))
                .forEach(env.getPropertySources()::addLast);
        connection = DriverManager.getConnection(env.getRequiredProperty("spring.datasource.url"),
                env.getRequiredProperty("spring.datasource.username"), env.getProperty("spring.datasource.password", ""));
        var source = new SingleConnectionDataSource(connection, true);
        db = new JdbcTemplate(source);
        for (String table : List.of("bar_blacklist", "post", "post_like", "notifications", "bar", "user", "comment")) {
            db.execute("CREATE TEMPORARY TABLE like_test_template LIKE " + table);
            db.execute("CREATE TEMPORARY TABLE " + table + " LIKE like_test_template");
            db.execute("DROP TEMPORARY TABLE like_test_template");
            assertTrue(db.queryForMap("SHOW CREATE TABLE " + table).get("Create Table")
                    .toString().contains("CREATE TEMPORARY TABLE"));
        }
        db.update("""
                INSERT INTO user(user_id,email,username,password,status) VALUES
                (3,'author@example.invalid','author','test',1),(4,'reader@example.invalid','reader','test',1)
                """);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        var bean = new MybatisSqlSessionFactoryBean();
        bean.setConfiguration(config);
        var pagination = new com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor();
        pagination.addInnerInterceptor(new com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor(
                com.baomidou.mybatisplus.annotation.DbType.MYSQL));
        bean.setPlugins(pagination);
        bean.setDataSource(source);
        bean.afterPropertiesSet();
        config.addMapper(BarMapper.class);
        config.addMapper(BarBlacklistMapper.class);
        config.addMapper(PostMapper.class);
        config.addMapper(PostLikeMapper.class);
        config.addMapper(NotificationMapper.class);
        config.addMapper(UserMapper.class);
        config.addMapper(CommentMapper.class);
        session = new SqlSessionTemplate(bean.getObject());
        var likeMapper = session.getMapper(PostLikeMapper.class);
        factory = new LettuceConnectionFactory("localhost", 6379);
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        String prefix = "test:" + UUID.randomUUID() + ":";
        redis.setKeySerializer(new StringRedisSerializer() {
            @Override public byte[] serialize(String key) { return super.serialize(prefix + key); }
        });
        access = new BarAccessService(session.getMapper(BarBlacklistMapper.class), redis);
        service = new PostLikeService(redis, likeMapper, session.getMapper(PostMapper.class),
                new TransactionTemplate(new DataSourceTransactionManager(source)),
                new NotificationService(session.getMapper(NotificationMapper.class)), access);
        posts = new PostService(session.getMapper(PostMapper.class), session.getMapper(BarMapper.class),
                session.getMapper(UserMapper.class), session.getMapper(CommentMapper.class), likeMapper, access);
        likedPosts = new UserLikedPostService(redis, session.getMapper(PostMapper.class), session.getMapper(BarMapper.class));
    }

    @BeforeEach
    void reset() {
        db.update("DELETE FROM bar_blacklist");
        db.update("DELETE FROM comment");
        db.update("DELETE FROM notifications");
        db.update("DELETE FROM post_like");
        db.update("DELETE FROM post");
        db.update("DELETE FROM bar");
        db.update("INSERT INTO bar(bar_id,bar_name,create_id,status) VALUES(7,'visible',3,1),(8,'blocked',3,0)");
        db.update("INSERT INTO post(post_id,bar_id,author_id,title,content) VALUES(12,7,3,'test','test')");
    }

    @AfterEach
    void cleanRedis() { redis.delete(KEYS); redis.delete("bar:blacklist:{7}:4"); }

    @AfterAll
    static void close() throws Exception {
        if (connection != null) connection.close();
        if (factory != null) factory.destroy();
    }

    @Test
    void missingUserIndexReturnsEmptyWithoutInitialization() {
        assertEquals(0, likedPosts.getLikes(1, USER).getTotal());
        assertEquals(0L, redis.countExistingKeys(KEYS));
    }

    @Test
    void likedPostsRespectBarAndPostBlocksEvenForOwnHiddenPosts() {
        db.update("""
                INSERT INTO post(post_id,bar_id,author_id,title,content,status,moderation_status) VALUES
                (13,7,3,'blocked','test',2,0),
                (14,8,3,'hidden','test',2,1),
                (15,8,3,'public','test',1,1),
                (16,9,3,'missing','test',1,1)
                """);
        for (int id = 12; id <= 16; id++) {
            db.update("INSERT INTO post_like(post_id,user_id,status,version) VALUES(?,3,1,1)", id);
            redis.opsForZSet().add("like:posts:{3}", Integer.toString(id), id);
        }
        var visible = likedPosts.getLikes(1, USER);
        assertEquals(1, visible.getTotal());
        assertEquals(12, visible.getRecords().getFirst().getPostId());
        assertEquals(5L, redis.opsForZSet().size("like:posts:{3}"));

        db.update("UPDATE post SET moderation_status=1 WHERE post_id=13");
        var restored = likedPosts.getLikes(1, USER);
        assertEquals(2, restored.getTotal());
        assertEquals(13, restored.getRecords().getFirst().getPostId());
        assertFalse(restored.getRecords().getFirst().getCanLike());
    }

    @Test
    void userListFiltersVisibilityAndUncommittedOrCancelledIndexMembersBeforePaging() {
        for (int id = 20; id < 45; id++) {
            db.update("INSERT INTO post(post_id,bar_id,author_id,title,content,status) VALUES(?,7,4,'list','list',1)", id);
            db.update("INSERT INTO post_like(post_id,user_id,status,version) VALUES(?,3,1,1)", id);
        }
        db.update("UPDATE post SET moderation_status=0 WHERE post_id=20");
        db.update("UPDATE post SET status=2 WHERE post_id IN (21,22)");
        db.update("UPDATE post SET author_id=3 WHERE post_id=22");
        db.update("UPDATE post_like SET status=0 WHERE post_id=23");
        for (int id = 20; id < 45; id++) redis.opsForZSet().add("like:posts:{3}", Integer.toString(id), id);
        redis.opsForZSet().add("like:posts:{3}", "999", 999);
        var first = likedPosts.getLikes(1, USER);
        assertEquals(22, first.getTotal());
        assertEquals(20, first.getRecords().size());
        assertEquals(44, first.getRecords().getFirst().getPostId());
        assertTrue(first.getRecords().stream().allMatch(vo -> vo.getLiked() && vo.getCanLike()));
        var second = likedPosts.getLikes(2, USER);
        assertEquals(2, second.getRecords().size());
        var hidden = second.getRecords().stream().filter(vo -> vo.getPostId() == 22).findFirst().orElseThrow();
        assertTrue(hidden.getLiked()); assertFalse(hidden.getCanLike());
        assertEquals(0, likedPosts.getLikes(1, new LoginUser(4)).getTotal());
        assertThrows(BusinessException.class, () -> likedPosts.getLikes(1, null));
        assertThrows(BusinessException.class, () -> likedPosts.getLikes(0, USER));
    }

    private void check(int status, int version, int count) {
        assertEquals(status, db.queryForObject("SELECT status FROM post_like WHERE user_id=3", Integer.class));
        assertEquals(version, db.queryForObject("SELECT version FROM post_like WHERE user_id=3", Integer.class));
        assertEquals(count, db.queryForObject("SELECT like_count FROM post", Integer.class));
    }

    private List<String> notificationKeys() {
        return db.queryForList("SELECT event_key FROM notifications ORDER BY notification_id", String.class);
    }

    @Test
    void notifiesOnlyForNewLikesAndKeepsReadStateOnRetryAndCancellation() {
        db.update("UPDATE post SET author_id=4");
        service.postLike(USER, 12, 0);
        assertTrue(notificationKeys().isEmpty());
        service.postLike(USER, 12, 1);
        assertEquals(List.of("LIKE:3:12:1"), notificationKeys());
        assertEquals(1, db.queryForObject("""
                SELECT COUNT(*) FROM notifications WHERE sender_id=3 AND receiver_id=4
                  AND type=3 AND post_id=12 AND comment_id IS NULL AND root_id IS NULL AND is_read=0
                """, Integer.class));
        db.update("UPDATE notifications SET is_read=1, read_time=NOW(3)");
        var original = db.queryForMap("SELECT * FROM notifications");
        service.postLike(USER, 12, 1);
        service.postLike(USER, 12, 0);
        assertEquals(original, db.queryForMap("SELECT * FROM notifications"));
        service.postLike(USER, 12, 1);
        check(1, 3, 1);
        assertEquals(List.of("LIKE:3:12:1", "LIKE:3:12:3"), notificationKeys());
    }

    @Test
    void advancingVersionWithoutChangingPersistedLikeDoesNotNotifyAgain() {
        db.update("UPDATE post SET author_id=4");
        service.postLike(USER, 12, 1);
        // 模拟取消版本 2 尚未落库，再点赞的版本 3 先到达数据库。
        redis.opsForSet().remove(KEYS.get(0), "3");
        redis.opsForHash().put(KEYS.get(2), "3", "2");
        service.postLike(USER, 12, 1);
        check(1, 3, 1);
        assertEquals(List.of("LIKE:3:12:1"), notificationKeys());
    }

    @Test
    void notificationFailureRollsBackMysqlAndSameRedisVersionCanRetry() {
        db.update("UPDATE post SET author_id=4");
        db.execute("ALTER TABLE notifications ADD CONSTRAINT chk_test_like_failure CHECK (type <> 3)");
        try {
            var failure = assertThrows(DataAccessException.class, () -> service.postLike(USER, 12, 1));
            assertTrue(failure.getMostSpecificCause().getMessage().contains("chk_test_like_failure"),
                    failure::getMessage);
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM post_like", Integer.class));
            assertEquals(0, db.queryForObject("SELECT like_count FROM post", Integer.class));
            assertTrue(notificationKeys().isEmpty());
            assertTrue(redis.opsForSet().isMember(KEYS.get(0), "3"));
            assertEquals("1", redis.opsForHash().get(KEYS.get(2), "3"));
        } finally {
            db.execute("ALTER TABLE notifications DROP CHECK chk_test_like_failure");
        }
        // 上次 Lua 成功、MySQL 回滚。屏蔽期间不能借重试补写关系或发送通知。
        db.update("UPDATE post SET moderation_status=0");
        assertLikeAndCancelRejected();
        assertEquals("1", redis.opsForHash().get(KEYS.get(2), "3"));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM post_like", Integer.class));
        assertTrue(notificationKeys().isEmpty());
        db.update("UPDATE post SET moderation_status=1");
        service.postLike(USER, 12, 1);
        service.postLike(USER, 12, 1);
        check(1, 1, 1);
        assertEquals(List.of("LIKE:3:12:1"), notificationKeys());
    }

    @Test
    void detailReflectsPersistedLikeAndCancellation() {
        assertFalse(posts.getPostDetail(12, USER).getLiked());
        service.postLike(USER, 12, 1);
        var liked = posts.getPostDetail(12, USER);
        assertTrue(liked.getLiked());
        assertTrue(liked.getCanLike());
        assertEquals(1L, liked.getLikeCount());
        var other = posts.getPostDetail(12, new LoginUser(4));
        assertFalse(other.getLiked());
        assertEquals(1L, other.getLikeCount());
        service.postLike(USER, 12, 0);
        var cancelled = posts.getPostDetail(12, USER);
        assertFalse(cancelled.getLiked());
        assertEquals(0L, cancelled.getLikeCount());
        service.postLike(USER, 12, 1);
        cleanRedis();
        assertTrue(posts.getPostDetail(12, USER).getLiked());
    }

    @Test
    void repeatedOperationsAndIndependentUsers() {
        service.postLike(USER, 12, 0);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM post_like", Integer.class));
        service.postLike(USER, 12, 1);
        service.postLike(USER, 12, 1);
        assertNotNull(redis.opsForZSet().score("like:posts:{3}", "12"));
        check(1, 1, 1);
        assertTrue(notificationKeys().isEmpty());
        service.postLike(new LoginUser(4), 12, 1);
        check(1, 1, 2);
        assertEquals(List.of("LIKE:4:12:1"), notificationKeys());
        service.postLike(USER, 12, 0);
        service.postLike(USER, 12, 0);
        assertNull(redis.opsForZSet().score("like:posts:{3}", "12"));
        check(0, 2, 1);
        assertEquals("1", redis.opsForValue().get(KEYS.get(1)));
        assertEquals("2", redis.opsForHash().get(KEYS.get(2), "3"));
        service.postLike(USER, 12, 1);
        check(1, 3, 2);
    }

    @Test
    void olderVersionCannotOverwriteDatabase() {
        db.update("UPDATE post SET author_id=4");
        db.update("INSERT INTO post_like(post_id,user_id,status,version) VALUES(12,3,0,2)");
        service.postLike(USER, 12, 1);
        check(0, 2, 0);
        assertTrue(notificationKeys().isEmpty());
    }

    @Test
    void skippedIntermediateVersionOnlyAdvancesVersion() {
        redis.opsForSet().add(KEYS.get(0), "3");
        redis.opsForHash().put(KEYS.get(2), "3", "1");
        service.postLike(USER, 12, 0);
        check(0, 2, 0);
    }

    @Test
    void failedDecrementRollsBackRelationAndSameRequestCanRetry() {
        service.postLike(USER, 12, 1);
        db.update("UPDATE post SET like_count=0");
        assertThrows(BusinessException.class, () -> service.postLike(USER, 12, 0));
        check(1, 1, 0);
        db.update("UPDATE post SET like_count=1");
        service.postLike(USER, 12, 0);
        check(0, 2, 0);
    }

    // 同一篇帖子的不同入口必须遵循相同的管理状态，作者隐藏和管理屏蔽互不覆盖。
    @Nested
    class VisibilityRegression {
        private final LoginUser reader = new LoginUser(4);
        private final PostMapper postMapper = session.getMapper(PostMapper.class);
        private final BarMapper bars = session.getMapper(BarMapper.class);
        private final UserMapper users = session.getMapper(UserMapper.class);
        private final CommentMapper comments = session.getMapper(CommentMapper.class);
        private final NotificationMapper notifications = session.getMapper(NotificationMapper.class);
        private final PostListLikeService likes = new PostListLikeService(session.getMapper(PostLikeMapper.class));
        private final RecommendService home = new RecommendService(postMapper, users, bars, likes);
        private final SearchService search = new SearchService(postMapper, users, bars, likes);
        private final UserPostService profile = new UserPostService(users, postMapper, bars, likes);
        private final BarPostService feed = new BarPostService(bars, postMapper, users, likes, access);
        private final NotificationInboxService inbox = new NotificationInboxService(notifications, users, postMapper, comments);
        private final CommentService discussion = new CommentService(comments, postMapper, users,
                new NotificationService(notifications), bars, access);

        @BeforeEach
        void prepareDiscussion() {
            service.postLike(USER, 12, 1);
            service.postLike(reader, 12, 1);
            db.update("INSERT INTO comment(post_id,author_id,content) VALUES(12,4,'reply')");
            db.update("UPDATE post SET `count`=1 WHERE post_id=12");
        }

        @Test
        void managementLinksAreOnlyForBarOwnerOrAdmin() {
            assertTrue(posts.getPostDetail(12, USER).isCanManage());
            assertTrue(posts.getPostDetail(12, new LoginUser(4, 1)).isCanManage());
            assertFalse(posts.getPostDetail(12, reader).isCanManage());
            assertFalse(posts.getPostDetail(12, null).isCanManage());
        }

        @Test
        void blacklistProtectsDirectRequestsAndPagedLists() {
            db.update("INSERT INTO bar_blacklist(bar_id,user_id,status) VALUES(7,4,0)");
            assertEquals(0, home.getRecommend(1, "latest", reader).getTotal());
            assertEquals(0, profile.getUserPosts(3, 1, reader).getTotal());
            assertEquals(0, search.getPostSearch("test", 1, reader).getTotal());
            assertEquals(0, likedPosts.getLikes(1, reader).getTotal());
            assertEquals(1, home.getRecommend(1, "hot", USER).getTotal());
            assertThrows(BusinessException.class, () -> feed.getBarPosts(7, 1, reader));
            assertThrows(BusinessException.class, () -> posts.getPostDetail(12, reader));
            assertThrows(BusinessException.class, () -> discussion.getPostComments(1, 12, reader));
            assertThrows(BusinessException.class, () -> discussion.getReplies(1, 12, 1, reader));
            var comment = new org.example.onlinechat.post.pojo.dto.CreateCommentDto();
            comment.setContent("blocked");
            assertEquals(ErrorCode.BAR_ACCESS_DENIED, assertThrows(BusinessException.class,
                    () -> discussion.createComment(reader, 12, comment)).getErrorCode());
            comment.setParentId(db.queryForObject("SELECT comment_id FROM comment WHERE post_id=12", Integer.class));
            assertEquals(ErrorCode.BAR_ACCESS_DENIED, assertThrows(BusinessException.class,
                    () -> discussion.createComment(reader, 12, comment)).getErrorCode());
            assertThrows(BusinessException.class, () -> discussion.deleteComment(reader, 12, comment.getParentId()));
            assertEquals(1, db.queryForObject("SELECT `count` FROM post WHERE post_id=12", Integer.class));
            assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM comment WHERE post_id=12", Integer.class));
            assertThrows(BusinessException.class, () -> service.postLike(reader, 12, 0));
            var dto = new org.example.onlinechat.post.pojo.dto.CreatePostDto();
            dto.setBarId(7);
            assertEquals(ErrorCode.BAR_ACCESS_DENIED, assertThrows(BusinessException.class,
                    () -> posts.createPost(dto, 4)).getErrorCode());
            assertEquals(2, db.queryForObject("SELECT like_count FROM post WHERE post_id=12", Integer.class));
        }

        @ParameterizedTest(name = "作者状态 {0}，帖子管理状态 {1}，吧状态 {2}")
        @CsvSource({
                "1,1,1,true,true",
                "2,1,1,false,true",
                "1,0,1,false,false",
                "2,0,1,false,false",
                "1,1,0,false,false",
                "2,1,0,false,false",
                "1,0,0,false,false"
        })
        void samePostAcrossEntries(int status, int moderation, int barStatus, boolean visible, boolean ownerVisible) {
            db.update("UPDATE post SET status=?, moderation_status=? WHERE post_id=12", status, moderation);
            db.update("UPDATE bar SET status=? WHERE bar_id=7", barStatus);
            int publicCount = visible ? 1 : 0;
            assertEquals(publicCount, home.getRecommend(1, "hot", null).getTotal());
            assertEquals(publicCount, home.getRecommend(1, "latest", USER).getTotal());
            assertEquals(publicCount, search.getPostSearch("test", 1, USER).getTotal());
            if (barStatus == 1) {
                assertEquals(publicCount, feed.getBarPosts(7, 1, USER).getTotal());
            } else {
                assertEquals(ErrorCode.BAR_NOT_FOUND, assertThrows(BusinessException.class,
                        () -> feed.getBarPosts(7, 1, USER)).getErrorCode());
            }
            assertAccess(USER, ownerVisible);
            assertAccess(reader, visible);
            assertAccess(new LoginUser(4, 1), visible);
            var notice = inbox.list(USER, 1, "like").getRecords().getFirst();
            assertEquals(ownerVisible, notice.isTargetAvailable());
            assertEquals(ownerVisible ? "test" : null, notice.getPostTitle());
            assertEquals(1, inbox.unreadCount(USER));
            check(1, 1, 2);
        }

        private void assertAccess(LoginUser viewer, boolean allowed) {
            assertEquals(allowed ? 1 : 0, profile.getUserPosts(3, 1, viewer).getTotal());
            assertEquals(allowed ? 1 : 0, likedPosts.getLikes(1, viewer).getTotal());
            if (allowed) {
                assertTrue(posts.getPostDetail(12, viewer).getLiked());
                assertEquals(1, discussion.getPostComments(1, 12, viewer).getTotal());
            } else {
                assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                        () -> posts.getPostDetail(12, viewer)).getErrorCode());
                assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                        () -> discussion.getPostComments(1, 12, viewer)).getErrorCode());
            }
        }

        @Test
        void liftingBothBlocksPreservesHiddenStateAndLikesUntilAuthorRestores() {
            posts.hidePost(12, USER);
            db.update("UPDATE post SET moderation_status=0 WHERE post_id=12");
            db.update("UPDATE bar SET status=0 WHERE bar_id=7");
            assertAccess(USER, false);
            db.update("UPDATE post SET moderation_status=1 WHERE post_id=12");
            assertAccess(USER, false);
            db.update("UPDATE bar SET status=1 WHERE bar_id=7");
            assertAccess(USER, true);
            assertAccess(reader, false);
            assertFalse(posts.getPostDetail(12, USER).getCanLike());
            posts.restorePost(12, USER);
            assertAccess(reader, true);
            assertEquals(1, inbox.unreadCount(USER));
            check(1, 1, 2);
        }
    }

    @Test
    void rejectsInvalidOrInvisibleTargetsBeforeRedis() {
        assertThrows(BusinessException.class, () -> service.postLike(null, 12, 1));
        assertThrows(BusinessException.class, () -> service.postLike(USER, 12, 2));
        assertThrows(BusinessException.class, () -> service.postLike(USER, 12, null));
        db.update("UPDATE post SET status=2");
        assertLikeAndCancelRejected();
        db.update("UPDATE post SET status=1, moderation_status=0");
        assertLikeAndCancelRejected();
        db.update("UPDATE post SET moderation_status=1, bar_id=8");
        assertLikeAndCancelRejected();
        db.update("UPDATE post SET bar_id=9");
        assertLikeAndCancelRejected();
        db.update("DELETE FROM post");
        assertLikeAndCancelRejected();
        assertEquals(0L, redis.countExistingKeys(KEYS));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM post_like", Integer.class));
        assertTrue(notificationKeys().isEmpty());
    }

    private void assertLikeAndCancelRejected() {
        for (int status : List.of(0, 1)) {
            var failure = assertThrows(BusinessException.class, () -> service.postLike(USER, 12, status));
            assertEquals(ErrorCode.POST_NOT_FOUND, failure.getErrorCode());
        }
    }

    @Test
    void moderationPreservesExistingLikeUntilCancellationAfterUnblocking() {
        db.update("UPDATE post SET author_id=4");
        service.postLike(USER, 12, 1);
        var score = redis.opsForZSet().score("like:posts:{3}", "12");
        assertNotNull(score);

        db.update("UPDATE post SET moderation_status=0");
        assertLikeAndCancelRejected();
        db.update("UPDATE post SET moderation_status=1");
        db.update("UPDATE bar SET status=0 WHERE bar_id=7");
        assertLikeAndCancelRejected();
        check(1, 1, 1);
        assertTrue(redis.opsForSet().isMember(KEYS.get(0), "3"));
        assertEquals("1", redis.opsForValue().get(KEYS.get(1)));
        assertEquals("1", redis.opsForHash().get(KEYS.get(2), "3"));
        assertEquals(score, redis.opsForZSet().score("like:posts:{3}", "12"));

        db.update("UPDATE bar SET status=1 WHERE bar_id=7");
        service.postLike(USER, 12, 0);
        check(0, 2, 0);
        assertNull(redis.opsForZSet().score("like:posts:{3}", "12"));
        assertEquals(List.of("LIKE:3:12:1"), notificationKeys());
    }
}
