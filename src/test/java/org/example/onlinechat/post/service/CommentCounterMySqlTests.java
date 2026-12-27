package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.config.MybatisPlusConfig;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.service.NotificationService;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.dto.CreateCommentDto;
import org.example.onlinechat.post.pojo.dto.CreatePostDto;
import org.example.onlinechat.user.mapper.UserMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.context.annotation.*;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationTargetException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/** 真实 MySQL、Mapper 和 Spring 事务；所有写入仅针对本连接的临时表。 */
@EnabledIfSystemProperty(named = "verify.mysql", matches = "true")
class CommentCounterMySqlTests {
    private static Connection connection;
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static CommentService comments;
    private static PostService posts;
    private static boolean failCommentDelete;
    private static boolean missCommentDelete;

    @BeforeAll
    static void start() throws Exception {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
        var config = yaml.getObject();
        var environment = new StandardEnvironment();
        var auth = new Properties();
        auth.setProperty("user", environment.resolveRequiredPlaceholders(config.getProperty("spring.datasource.username")));
        auth.setProperty("password", environment.resolveRequiredPlaceholders(config.getProperty("spring.datasource.password", "")));
        auth.setProperty("connectTimeout", "5000"); auth.setProperty("socketTimeout", "10000");
        connection = DriverManager.getConnection(environment.resolveRequiredPlaceholders(config.getProperty("spring.datasource.url")), auth);
        try {
            // 同名临时表仅在这条连接内遮蔽业务表，关闭连接自动销毁；不复制业务数据。
            try (var statement = connection.createStatement()) {
                // MySQL 不允许目标和 LIKE 来源同名，先经独立临时模板复制结构。
                statement.execute("CREATE TEMPORARY TABLE bar_blacklist (bar_id INT, user_id INT, status INT)");
                statement.execute("CREATE TEMPORARY TABLE bar (bar_id INT PRIMARY KEY, status INT NOT NULL)");
                statement.execute("CREATE TEMPORARY TABLE counter_test_post_template LIKE post");
                statement.execute("CREATE TEMPORARY TABLE post LIKE counter_test_post_template");
                statement.execute("DROP TEMPORARY TABLE counter_test_post_template");
                statement.execute("CREATE TEMPORARY TABLE counter_test_comment_template LIKE comment");
                statement.execute("CREATE TEMPORARY TABLE comment LIKE counter_test_comment_template");
                statement.execute("DROP TEMPORARY TABLE counter_test_comment_template");
                statement.execute("CREATE TEMPORARY TABLE counter_test_notification_template LIKE notifications");
                statement.execute("CREATE TEMPORARY TABLE notifications LIKE counter_test_notification_template");
                statement.execute("DROP TEMPORARY TABLE counter_test_notification_template");
                // 仅在临时表拒绝指定发送者，让真实通知 INSERT 失败，其他用户仍可正常写入。
                statement.execute("ALTER TABLE notifications ADD CONSTRAINT chk_test_notification_failure CHECK (sender_id <> 987654)");
                statement.execute("CREATE TEMPORARY TABLE `user` (user_id INT PRIMARY KEY, username VARCHAR(50), avatar VARCHAR(255))");
            }
            var dataSource = new SingleConnectionDataSource(connection, true);
            jdbc = new JdbcTemplate(dataSource);
            requireTemporaryTables();
            context = new AnnotationConfigApplicationContext();
            context.getBeanFactory().registerSingleton("dataSource", dataSource);
            context.register(Config.class); context.refresh();
            comments = context.getBean(CommentService.class);
            posts = context.getBean(PostService.class);
        } catch (Exception | Error e) {
            if (context != null) context.close();
            connection.close();
            throw e;
        }
    }

    private static void requireTemporaryTables() {
        for (String table : new String[]{"post", "comment", "user", "notifications", "bar"}) {
            var ddl = jdbc.queryForMap("SHOW CREATE TABLE `" + table + "`").get("Create Table");
            assertTrue(String.valueOf(ddl).contains("CREATE TEMPORARY TABLE"), "Refuse to write a persistent table");
        }
    }

    @BeforeEach
    void reset() {
        failCommentDelete = false; missCommentDelete = false;
        requireTemporaryTables();
        jdbc.update("DELETE FROM bar");
        jdbc.update("INSERT INTO bar VALUES(7,1),(8,0)");
        jdbc.update("DELETE FROM notifications");
        jdbc.update("DELETE FROM `user`");
        jdbc.update("DELETE FROM comment"); jdbc.update("DELETE FROM post");
        jdbc.update("INSERT INTO post(post_id,bar_id,author_id,title,content,status,`count`) VALUES(12,7,3,'test','test',1,0),(13,7,9,'other','other',1,4)");
    }

    @AfterAll
    static void stop() throws Exception {
        if (context != null) context.close();
        if (connection != null && !connection.isClosed()) connection.close();
    }

    private CreateCommentDto dto() {
        var dto = new CreateCommentDto(); dto.setContent("test comment"); return dto;
    }

    @Test
    void editPreservesMetadataCountersAndVisibilityInRealMysql() {
        var dto = new org.example.onlinechat.post.pojo.dto.EditPostDto();
        dto.setTitle("字".repeat(30)); dto.setContent("文".repeat(1000));
        jdbc.update("UPDATE post SET status=2, like_count=8, create_time='2020-01-01 00:00:00', update_time='2020-01-01 00:00:00' WHERE post_id=12");
        posts.editPost(12, dto, new LoginUser(3));
        assertEquals(dto.getTitle(), jdbc.queryForObject("SELECT title FROM post WHERE post_id=12", String.class));
        assertEquals(dto.getContent(), jdbc.queryForObject("SELECT content FROM post WHERE post_id=12", String.class));
        assertEquals(2, jdbc.queryForObject("SELECT status FROM post WHERE post_id=12", Integer.class));
        assertEquals(8, jdbc.queryForObject("SELECT like_count FROM post WHERE post_id=12", Integer.class));
        assertEquals(0, count(12));
        assertEquals(2020, jdbc.queryForObject("SELECT YEAR(create_time) FROM post WHERE post_id=12", Integer.class));
        assertTrue(jdbc.queryForObject("SELECT update_time > '2020-01-01 00:00:00' FROM post WHERE post_id=12", Boolean.class));
        // 相同内容再次保存也应成功。
        posts.editPost(12, dto, new LoginUser(3));
    }
    private long count(int id) { return jdbc.queryForObject("SELECT `count` FROM post WHERE post_id=?", Long.class, id); }
    private long commentRows() { return jdbc.queryForObject("SELECT COUNT(*) FROM comment WHERE post_id=12", Long.class); }

    @Test
    void createCommitsCommentAndAtomicIncrementForOnlyItsPost() {
        comments.createComment(new LoginUser(3), 12, dto());
        comments.createComment(new LoginUser(9), 12, dto());
        assertEquals(2, count(12)); assertEquals(2, commentRows()); assertEquals(4, count(13));
    }

    private CreateCommentDto replyTo(int parentId) {
        var reply = dto();
        reply.setParentId(parentId);
        return reply;
    }

    private long replies(int rootId) {
        return jdbc.queryForObject("SELECT reply_count FROM comment WHERE comment_id=?", Long.class, rootId);
    }

    private int notificationCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications", Integer.class);
    }

    private void assertNotification(int sender, int receiver, int commentId, Integer rootId) {
        String key = (rootId == null ? "COMMENT:" : "REPLY:") + commentId;
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM notifications
                WHERE sender_id=? AND receiver_id=? AND type=? AND post_id=12
                  AND comment_id=? AND root_id <=> ? AND event_key=? AND is_read=0
                """, Integer.class, sender, receiver, rootId == null ? 1 : 2, commentId, rootId, key));
    }

    @Test
    void notifiesPostAuthorThenOnlyTheDirectReplyTarget() {
        int root = comments.createComment(new LoginUser(300), 12, dto()).getCommentId();
        int direct = comments.createComment(new LoginUser(400), 12, replyTo(root)).getCommentId();
        int nested = comments.createComment(new LoginUser(3), 12, replyTo(direct)).getCommentId();
        assertEquals(3, notificationCount());
        assertNotification(300, 3, root, null);
        assertNotification(400, 300, direct, root);
        assertNotification(3, 400, nested, root);
    }

    @Test
    void selfCommentsAndSelfRepliesCommitWithoutNotifications() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        comments.createComment(new LoginUser(3), 12, replyTo(root));
        assertEquals(0, notificationCount());
        assertEquals(2, commentRows());
        assertEquals(2, count(12));
        assertEquals(1, replies(root));
    }

    private void assertNotificationInsertFails(CreateCommentDto request) {
        var failure = assertThrows(DataAccessException.class,
                () -> comments.createComment(new LoginUser(987654), 12, request));
        assertTrue(failure.getMostSpecificCause().getMessage().contains("chk_test_notification_failure"),
                failure::getMessage);
    }

    @Test
    void failedNotificationRollsBackRootInsertAndPostCount() {
        assertNotificationInsertFails(dto());
        assertEquals(0, commentRows());
        assertEquals(0, count(12));
        assertEquals(0, notificationCount());
    }

    @Test
    void failedNotificationRollsBackNestedReplyAndBothCountsButKeepsEarlierRows() {
        int root = comments.createComment(new LoginUser(300), 12, dto()).getCommentId();
        int direct = comments.createComment(new LoginUser(400), 12, replyTo(root)).getCommentId();
        assertNotificationInsertFails(replyTo(direct));
        assertEquals(2, commentRows());
        assertEquals(2, count(12));
        assertEquals(1, replies(root));
        assertEquals(2, notificationCount());
        assertNotification(300, 3, root, null);
        assertNotification(400, 300, direct, root);
    }

    @Test
    void directAndNestedRepliesShareRootButKeepTheirOwnTargets() {
        var root = comments.createComment(new LoginUser(300), 12, dto()).getCommentId();
        var first = comments.createComment(new LoginUser(90), 12, replyTo(root));
        var nested = comments.createComment(new LoginUser(90), 12, replyTo(first.getCommentId()));
        assertEquals(root, first.getParentId());
        assertEquals(first.getCommentId(), nested.getParentId());
        var mapper = context.getBean(CommentMapper.class);
        var direct = mapper.selectById(first.getCommentId());
        var reply = mapper.selectById(nested.getCommentId());
        assertEquals(root, direct.getRootId());
        assertEquals(root, direct.getParentId());
        assertEquals(300, direct.getReplyUserId());
        assertEquals(root, reply.getRootId());
        assertEquals(first.getCommentId(), reply.getParentId());
        assertEquals(90, reply.getReplyUserId());
        assertEquals(3, count(12));
        assertEquals(3, commentRows());
        assertEquals(2, replies(root));
        assertEquals(0, replies(first.getCommentId()));

        var page = comments.getPostComments(1, 12, null);
        assertEquals(1, page.getTotal());
        assertEquals(1, page.getRecords().size());
        assertEquals(root, page.getRecords().getFirst().getCommentId());
        assertEquals(2, page.getRecords().getFirst().getReplyCount());
    }

    @Test
    void previewsLimitEachRootIndependentlyAndResolveBothUsers() {
        jdbc.update("INSERT INTO `user` (user_id, username) VALUES (80,'alice'),(90,'bob'),(91,'carol')");
        jdbc.update("""
                INSERT INTO comment(comment_id,post_id,author_id,content,reply_count) VALUES
                (101,12,80,'first',4),(102,12,80,'second',1),(103,12,80,'empty',0)
                """);
        jdbc.update("""
                INSERT INTO comment(comment_id,post_id,author_id,root_id,parent_id,reply_user_id,content,moderation_status,create_time)
                VALUES (201,12,90,101,101,80,'blocked',0,'2024-01-01'),
                       (202,12,90,101,101,80,'first',1,'2024-01-02'),
                       (203,12,91,101,202,90,'nested',1,'2024-01-02'),
                       (204,12,90,101,101,80,'fourth',1,'2024-01-04'),
                       (205,12,90,101,101,80,'third',1,'2024-01-03'),
                       (206,12,92,102,102,80,'other root',1,'2024-01-05'),
                       (207,13,90,101,101,80,'other post',1,'2024-01-01')
                """);
        var page = comments.getPostComments(1, 12, new LoginUser(91));
        assertEquals(3, page.getTotal());
        var roots = page.getRecords();
        assertEquals(4, roots.getFirst().getReplyCount());
        var replies = roots.getFirst().getReplies();
        assertEquals(java.util.List.of(202, 203, 205), replies.stream().map(r -> r.getCommentId()).toList());
        assertEquals("alice", replies.getFirst().getReplyUser().getUsername());
        assertFalse(replies.getFirst().getCanDelete());
        assertEquals(202, replies.get(1).getParentId());
        assertEquals("carol", replies.get(1).getAuthor().getUsername());
        assertEquals("bob", replies.get(1).getReplyUser().getUsername());
        assertTrue(replies.get(1).getCanDelete());
        assertEquals(1, roots.get(1).getReplies().size());
        assertEquals(206, roots.get(1).getReplies().getFirst().getCommentId());
        assertEquals("未知用户", roots.get(1).getReplies().getFirst().getAuthor().getUsername());
        assertTrue(roots.get(2).getReplies().isEmpty());
        var expanded = comments.getReplies(1, 12, 101, new LoginUser(91));
        assertEquals(4, expanded.getTotal());
        assertEquals(replies, expanded.getRecords().subList(0, 3));
        assertEquals(204, expanded.getRecords().getLast().getCommentId());
        assertTrue(comments.getReplies(1, 12, 103, null).getRecords().isEmpty());
        assertFalse(comments.getPostComments(1, 12, null).getRecords().getFirst().getReplies().get(1).getCanDelete());
    }

    @Test
    void emptyPageAndRootsWithoutRepliesNeedNoPreviewQuery() {
        assertTrue(comments.getPostComments(1, 12, null).getRecords().isEmpty());
        comments.createComment(new LoginUser(3), 12, dto());
        assertTrue(comments.getPostComments(1, 12, null).getRecords().getFirst().getReplies().isEmpty());
    }

    @Test
    void repliesUseStablePagesWhenCreationTimesMatch() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        for (int i = 0; i < 21; i++) {
            comments.createComment(new LoginUser(9), 12, replyTo(root));
        }
        jdbc.update("UPDATE comment SET create_time='2024-01-01' WHERE root_id=?", root);
        var first = comments.getReplies(1, 12, root, null);
        var second = comments.getReplies(2, 12, root, new LoginUser(9));
        assertEquals(21, first.getTotal());
        assertEquals(20, first.getRecords().size());
        assertEquals(2, second.getCurrent());
        assertEquals(1, second.getRecords().size());
        assertTrue(first.getRecords().getLast().getCommentId() < second.getRecords().getFirst().getCommentId());
        assertFalse(first.getRecords().getFirst().getCanDelete());
        assertTrue(second.getRecords().getFirst().getCanDelete());
        assertTrue(comments.getReplies(3, 12, root, null).getRecords().isEmpty());
    }

    @Test
    void repliesRequireValidPageAndVisibleRootInSamePost() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        int child = comments.createComment(new LoginUser(9), 12, replyTo(root)).getCommentId();
        assertEquals(ErrorCode.VALIDATION_FAILED, assertThrows(BusinessException.class,
                () -> comments.getReplies(0, 12, root, null)).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_FAILED, assertThrows(BusinessException.class,
                () -> comments.getReplies(1, 12, 0, null)).getErrorCode());
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.getReplies(1, 13, root, null)).getErrorCode());
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.getReplies(1, 12, child, null)).getErrorCode());
        jdbc.update("UPDATE comment SET moderation_status=0 WHERE comment_id=?", root);
        assertEquals(child, comments.getReplies(1, 12, root, null).getRecords().getFirst().getCommentId());
    }

    @Test
    void repliesRespectHiddenAndBlockedPosts() {
        int root = comments.createComment(new LoginUser(9), 12, dto()).getCommentId();
        comments.createComment(new LoginUser(9), 12, replyTo(root));
        jdbc.update("UPDATE post SET status=2 WHERE post_id=12");
        assertEquals(1, comments.getReplies(1, 12, root, new LoginUser(3)).getTotal());
        assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.getReplies(1, 12, root, null)).getErrorCode());
        assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.getReplies(1, 12, root, new LoginUser(9))).getErrorCode());
        jdbc.update("UPDATE post SET moderation_status=0 WHERE post_id=12");
        assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.getReplies(1, 12, root, new LoginUser(3))).getErrorCode());
    }

    private void assertRejected(int postId, int parentId) {
        var failure = assertThrows(BusinessException.class,
                () -> comments.createComment(new LoginUser(9), postId, replyTo(parentId)));
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, failure.getErrorCode());
    }

    @Test
    void rejectsMissingCrossPostAndBlockedTargetsWithoutChangingCounts() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        assertRejected(12, root + 1);
        assertRejected(13, root);
        jdbc.update("UPDATE comment SET moderation_status=0 WHERE comment_id=?", root);
        assertRejected(12, root);
        assertEquals(1, count(12));
        assertEquals(4, count(13));
        assertEquals(0, replies(root));
        assertEquals(1, commentRows());
    }

    @Test
    void deletedRootHidesOriginalFieldsAndDirectTargetButPreservesDiscussion() {
        var owner = new LoginUser(3);
        var responder = new LoginUser(9);
        int root = comments.createComment(owner, 12, dto()).getCommentId();
        int first = comments.createComment(responder, 12, replyTo(root)).getCommentId();
        int nested = comments.createComment(owner, 12, replyTo(first)).getCommentId();
        comments.deleteComment(owner, 12, root);

        var page = comments.getPostComments(1, 12, owner);
        assertEquals(1, page.getTotal());
        var placeholder = page.getRecords().getFirst();
        assertEquals(root, placeholder.getCommentId());
        assertTrue(placeholder.getDeleted());
        assertNull(placeholder.getContent());
        assertNull(placeholder.getAuthorId());
        assertNull(placeholder.getAuthor());
        assertNull(placeholder.getCreateTime());
        assertFalse(placeholder.getCanDelete());
        assertFalse(placeholder.getCanReply());
        assertEquals(2, placeholder.getReplyCount());

        var replies = comments.getReplies(1, 12, root, owner).getRecords();
        assertEquals(placeholder.getReplies(), replies);
        assertNull(replies.getFirst().getReplyUser());
        assertFalse(replies.getFirst().getCanDelete());
        assertEquals(9, replies.getLast().getReplyUser().getUserId());
        assertTrue(replies.getLast().getCanDelete());
        assertTrue(replies.stream().noneMatch(reply -> reply.getCanReply()));
        assertEquals(2, comments.getReplies(1, 12, root, null).getTotal());

        comments.deleteComment(owner, 12, nested);
        comments.deleteComment(responder, 12, first);
        assertEquals(0, comments.getPostComments(1, 12, null).getTotal());
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.getReplies(1, 12, root, null)).getErrorCode());
    }

    @Test
    void blockedRootsWithoutRepliesAndEmptyPlaceholdersAreExcludedFromBothQueries() {
        jdbc.update("""
                INSERT INTO comment(comment_id,post_id,author_id,content,reply_count,status,moderation_status) VALUES
                (101,12,3,'blocked',0,1,0),(102,12,3,'empty',0,2,1),(103,13,3,'other post',1,2,1)
                """);
        assertEquals(0, comments.getPostComments(1, 12, null).getTotal());
        for (int root : new int[]{101, 102, 103}) {
            assertEquals(ErrorCode.COMMENT_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> comments.getReplies(1, 12, root, null)).getErrorCode());
        }
    }

    @Test
    void blockedRootIsAnonymousAndReadOnlyButReplyOwnerCanDelete() {
        var owner = new LoginUser(3);
        var responder = new LoginUser(9);
        int root = comments.createComment(owner, 12, dto()).getCommentId();
        int reply = comments.createComment(responder, 12, replyTo(root)).getCommentId();
        jdbc.update("UPDATE comment SET moderation_status=0 WHERE comment_id=?", root);
        jdbc.update("UPDATE post SET `count`=1 WHERE post_id=12");

        var placeholder = comments.getPostComments(1, 12, owner).getRecords().getFirst();
        assertTrue(placeholder.getDeleted());
        assertNull(placeholder.getAuthor());
        assertNull(placeholder.getContent());
        assertNull(placeholder.getCreateTime());
        assertFalse(placeholder.getCanDelete());
        assertFalse(placeholder.getCanReply());
        var expanded = comments.getReplies(1, 12, root, owner);
        assertEquals(placeholder.getReplies(), expanded.getRecords());
        assertNull(expanded.getRecords().getFirst().getReplyUser());
        assertFalse(expanded.getRecords().getFirst().getCanReply());
        assertRejected(12, root);
        assertRejected(12, reply);
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.deleteComment(owner, 12, root)).getErrorCode());
        assertEquals(1, count(12));
        assertEquals(1, replies(root));

        comments.deleteComment(responder, 12, reply);
        assertEquals(0, count(12));
        assertEquals(0, comments.getPostComments(1, 12, owner).getTotal());
        assertEquals(1, commentRows());
        assertEquals(0, replies(root));
    }

    @Test
    void blockedIntermediateReplyIsHiddenAndCannotBeTargetedOrDeleted() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        var responder = new LoginUser(9);
        int child = comments.createComment(responder, 12, replyTo(root)).getCommentId();
        int nested = comments.createComment(new LoginUser(8), 12, replyTo(child)).getCommentId();
        jdbc.update("UPDATE comment SET moderation_status=0 WHERE comment_id=?", child);
        jdbc.update("UPDATE comment SET reply_count=1 WHERE comment_id=?", root);
        jdbc.update("UPDATE post SET `count`=2 WHERE post_id=12");
        var page = comments.getPostComments(1, 12, responder).getRecords().getFirst();
        var expanded = comments.getReplies(1, 12, root, responder);
        assertEquals(1, expanded.getTotal());
        assertEquals(page.getReplies(), expanded.getRecords());
        assertEquals(nested, page.getReplies().getFirst().getCommentId());
        assertNull(page.getReplies().getFirst().getReplyUser());
        assertRejected(12, child);
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.deleteComment(responder, 12, child)).getErrorCode());
        assertEquals(2, count(12));
        assertEquals(1, replies(root));

        comments.deleteComment(new LoginUser(3), 12, root);
        comments.deleteComment(new LoginUser(8), 12, nested);
        assertEquals(2, commentRows());
        assertEquals(0, comments.getPostComments(1, 12, null).getTotal());
    }

    @Test
    void unavailableBarRejectsReadingPostingAndDeletionWithoutChangingCounts() {
        var owner = new LoginUser(3);
        int root = comments.createComment(owner, 12, dto()).getCommentId();
        for (String sql : new String[]{"UPDATE bar SET status=0 WHERE bar_id=7", "DELETE FROM bar WHERE bar_id=7"}) {
            jdbc.update(sql);
            assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> comments.getPostComments(1, 12, owner)).getErrorCode());
            assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> comments.getReplies(1, 12, root, null)).getErrorCode());
            assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> comments.createComment(owner, 12, dto())).getErrorCode());
            assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> comments.createComment(owner, 12, replyTo(root))).getErrorCode());
            assertEquals(ErrorCode.POST_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> comments.deleteComment(owner, 12, root)).getErrorCode());
        }
        assertEquals(1, count(12));
        assertEquals(1, commentRows());
    }

    @Test
    void replyPermissionMatchesPostVisibilityAndLoginForBothLevels() {
        var owner = new LoginUser(3);
        int root = comments.createComment(owner, 12, dto()).getCommentId();
        comments.createComment(owner, 12, replyTo(root));
        var normal = comments.getPostComments(1, 12, owner).getRecords().getFirst();
        assertFalse(normal.getDeleted());
        assertTrue(normal.getCanReply());
        assertTrue(normal.getReplies().getFirst().getCanReply());
        assertFalse(comments.getPostComments(1, 12, null).getRecords().getFirst().getCanReply());
        assertFalse(comments.getReplies(1, 12, root, null).getRecords().getFirst().getCanReply());
        jdbc.update("UPDATE post SET status=2 WHERE post_id=12");
        var hidden = comments.getPostComments(1, 12, owner).getRecords().getFirst();
        assertFalse(hidden.getCanReply());
        assertTrue(hidden.getCanDelete());
        assertFalse(comments.getReplies(1, 12, root, owner).getRecords().getFirst().getCanReply());
    }

    @Test
    void rejectsReplyToActiveChildOfUnavailableRoot() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        var first = comments.createComment(new LoginUser(9), 12, replyTo(root));
        comments.deleteComment(new LoginUser(3), 12, root);
        assertRejected(12, first.getCommentId());
        assertEquals(1, count(12));
        assertEquals(1, replies(root));
        assertEquals(2, commentRows());
    }

    @Test
    void failedReplyInsertRollsBackBothCounts() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        var reply = replyTo(root);
        reply.setContent(null);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> comments.createComment(new LoginUser(9), 12, reply));
        assertEquals(1, count(12));
        assertEquals(1, commentRows());
        assertEquals(0, replies(root));
    }

    @Test
    void countOverflowRejectsCreationWithoutInsertingComment() {
        // 与实际 INT UNSIGNED 上限相同，严格模式下拒绝溢出而非截断。
        jdbc.execute("SET SESSION sql_mode = CONCAT(@@sql_mode, ',STRICT_TRANS_TABLES')");
        jdbc.update("UPDATE post SET `count`=4294967295 WHERE post_id=12");
        assertThrows(RuntimeException.class, () -> comments.createComment(new LoginUser(3), 12, dto()));
        assertEquals(0, commentRows()); assertEquals(4294967295L, count(12));
    }

    @Test
    void failedCommentInsertRollsBackThePriorIncrement() {
        var dto = dto(); dto.setContent(null);
        assertThrows(RuntimeException.class, () -> comments.createComment(new LoginUser(3), 12, dto));
        assertEquals(0, commentRows()); assertEquals(0, count(12));
    }

    @Test
    void deletingCommentCommitsDecrementAndCannotRepeatIt() {
        var created = comments.createComment(new LoginUser(3), 12, dto());
        comments.deleteComment(new LoginUser(3), 12, created.getCommentId());
        assertEquals(0, commentRows()); assertEquals(0, count(12));
        var failure = assertThrows(BusinessException.class, () -> comments.deleteComment(new LoginUser(3), 12, created.getCommentId()));
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, failure.getErrorCode()); assertEquals(0, count(12));
    }

    @Test
    void deletingIntermediateReplyPreservesLaterRepliesAndActiveRoot() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        int first = comments.createComment(new LoginUser(9), 12, replyTo(root)).getCommentId();
        int nested = comments.createComment(new LoginUser(8), 12, replyTo(first)).getCommentId();

        comments.deleteComment(new LoginUser(9), 12, first);
        assertEquals(2, count(12));
        assertEquals(1, replies(root));
        var remaining = comments.getReplies(1, 12, root, null).getRecords();
        assertEquals(1, remaining.size());
        assertEquals(nested, remaining.getFirst().getCommentId());
        assertEquals(9, remaining.getFirst().getReplyUser().getUserId());
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, assertThrows(BusinessException.class,
                () -> comments.deleteComment(new LoginUser(9), 12, first)).getErrorCode());
        assertEquals(2, count(12));
        assertEquals(1, replies(root));

        comments.deleteComment(new LoginUser(8), 12, nested);
        assertEquals(1, count(12));
        assertEquals(0, replies(root));
        assertEquals(1, commentRows());
    }

    @Test
    void lastReplyCleansDeletedRootWithoutDoubleDecrement() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        int first = comments.createComment(new LoginUser(9), 12, replyTo(root)).getCommentId();
        int second = comments.createComment(new LoginUser(8), 12, replyTo(root)).getCommentId();
        int other = comments.createComment(new LoginUser(9), 12, dto()).getCommentId();
        comments.deleteComment(new LoginUser(3), 12, root);
        assertEquals(2, jdbc.queryForObject("SELECT status FROM comment WHERE comment_id=?", Integer.class, root));
        assertEquals(2, replies(root));
        assertEquals(3, count(12));
        comments.deleteComment(new LoginUser(9), 12, first);
        assertEquals(1, replies(root));
        assertEquals(2, count(12));
        comments.deleteComment(new LoginUser(8), 12, second);
        assertEquals(1, count(12));
        assertEquals(1, commentRows());
        assertEquals(0, replies(other));
    }

    @Test
    void replyDeletionRequiresOwnerAndMatchingPost() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        int child = comments.createComment(new LoginUser(9), 12, replyTo(root)).getCommentId();
        assertEquals(ErrorCode.NO_PERMISSION, assertThrows(BusinessException.class,
                () -> comments.deleteComment(new LoginUser(3), 12, child)).getErrorCode());
        assertEquals(ErrorCode.NO_PERMISSION, assertThrows(BusinessException.class,
                () -> comments.deleteComment(new LoginUser(9), 13, child)).getErrorCode());
        assertEquals(2, count(12));
        assertEquals(4, count(13));
        assertEquals(1, replies(root));
        assertEquals(2, commentRows());
    }

    @Test
    void failedReplyDecrementRestoresDeletedReplyAndPostCount() {
        int root = comments.createComment(new LoginUser(3), 12, dto()).getCommentId();
        int child = comments.createComment(new LoginUser(9), 12, replyTo(root)).getCommentId();
        jdbc.update("UPDATE comment SET reply_count=0 WHERE comment_id=?", root);
        assertEquals(ErrorCode.UPDATE_FAILED, assertThrows(BusinessException.class,
                () -> comments.deleteComment(new LoginUser(9), 12, child)).getErrorCode());
        assertEquals(2, count(12));
        assertEquals(2, commentRows());
        assertEquals(0, replies(root));
    }

    @Test
    void failedDecrementRollsBackCommentDeletion() {
        var created = comments.createComment(new LoginUser(3), 12, dto());
        jdbc.update("UPDATE post SET `count`=0 WHERE post_id=12");
        var failure = assertThrows(BusinessException.class, () -> comments.deleteComment(new LoginUser(3), 12, created.getCommentId()));
        assertEquals(ErrorCode.UPDATE_FAILED, failure.getErrorCode());
        assertEquals(1, commentRows()); assertEquals(0, count(12));
    }

    @Test
    void permissionFailureLeavesBothRecordsUnchanged() {
        var created = comments.createComment(new LoginUser(3), 12, dto());
        assertThrows(BusinessException.class, () -> comments.deleteComment(new LoginUser(9), 12, created.getCommentId()));
        assertEquals(1, commentRows()); assertEquals(1, count(12));
    }

    @Test
    void hiddenPostAllowsOwnDeletionButNotNewComments() {
        var created = comments.createComment(new LoginUser(3), 12, dto());
        jdbc.update("UPDATE post SET status=2 WHERE post_id=12");
        assertThrows(BusinessException.class, () -> comments.createComment(new LoginUser(3), 12, dto()));
        assertEquals(1, count(12));
        comments.deleteComment(new LoginUser(3), 12, created.getCommentId());
        assertEquals(0, commentRows()); assertEquals(0, count(12));
    }

    @Test
    void permanentPostDeletionCleansCommentsAndOnlyTheTargetPost() {
        comments.createComment(new LoginUser(3), 12, dto());
        posts.deletePost(12, new LoginUser(3));
        assertEquals(0, commentRows());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE post_id=12", Long.class));
        assertEquals(4, count(13));
    }

    @Test
    void blockedAndMissingBarsRejectNewPosts() {
        var dto = new CreatePostDto();
        dto.setTitle("test");
        dto.setContent("test");
        for (int id : new int[]{8, 9}) {
            dto.setBarId(id);
            assertEquals(ErrorCode.BAR_NOT_FOUND, assertThrows(BusinessException.class,
                    () -> posts.createPost(dto, 3)).getErrorCode());
        }
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM post", Integer.class));
    }

    @Test
    void moderationProtectsContentAndCommentsUntilRestored() {
        var owner = new LoginUser(3);
        comments.createComment(owner, 12, dto());
        posts.hidePost(12, owner);
        jdbc.update("UPDATE post SET moderation_status=0 WHERE post_id=12");
        assertEquals(0, context.getBean(PostMapper.class).editContent(12, 3, "changed", "changed"));
        assertThrows(BusinessException.class, () -> posts.restorePost(12, owner));
        assertThrows(BusinessException.class, () -> posts.deletePost(12, owner));
        jdbc.update("UPDATE post SET moderation_status=1 WHERE post_id=12");
        jdbc.update("UPDATE bar SET status=0 WHERE bar_id=7");
        assertThrows(BusinessException.class, () -> posts.deletePost(12, owner));
        assertEquals(1, commentRows());
        assertEquals(2, jdbc.queryForObject("SELECT status FROM post WHERE post_id=12", Integer.class));
        jdbc.update("UPDATE bar SET status=1 WHERE bar_id=7");
        posts.restorePost(12, owner);
        assertEquals(1, jdbc.queryForObject("SELECT status FROM post WHERE post_id=12", Integer.class));
    }

    @Test
    void newlyCreatedPostStartsAtZero() {
        var dto = new CreatePostDto(); dto.setBarId(7); dto.setTitle("new post"); dto.setContent("new content");
        var created = posts.createPost(dto, 3);
        assertNotNull(created.getPostId()); assertEquals(0, count(created.getPostId()));
    }

    @Test
    void blockedPostCannotCreateOrDeleteCommentsOrChangeItsCount() {
        var created = comments.createComment(new LoginUser(3), 12, dto());
        jdbc.update("UPDATE post SET moderation_status=0 WHERE post_id=12");
        assertThrows(BusinessException.class, () -> comments.createComment(new LoginUser(3), 12, dto()));
        assertThrows(BusinessException.class, () -> comments.deleteComment(new LoginUser(3), 12, created.getCommentId()));
        assertEquals(1, commentRows()); assertEquals(1, count(12));
    }

    @Test
    void reconciliationScriptRepairsOnlyNormalCommentCountsInTemporaryTables() {
        comments.createComment(new LoginUser(3), 12, dto());
        jdbc.update("INSERT INTO comment(post_id,author_id,content,moderation_status,create_time) VALUES(12,3,'blocked',0,NOW())");
        jdbc.update("UPDATE post SET `count`=0,status=2 WHERE post_id=12");
        ScriptUtils.executeSqlScript(connection, new FileSystemResource("docs/sql/2026-12-11-reconcile-post-comment-count.sql"));
        assertEquals(1, count(12)); assertEquals(0, count(13));
        assertEquals(2, commentRows());
    }

    @Test
    void missedConditionalDeleteRollsBackThePriorDecrement() {
        var created = comments.createComment(new LoginUser(3), 12, dto());
        missCommentDelete = true;
        var failure = assertThrows(BusinessException.class,
                () -> comments.deleteComment(new LoginUser(3), 12, created.getCommentId()));
        assertEquals(ErrorCode.COMMENT_NOT_FOUND, failure.getErrorCode());
        assertEquals(1, commentRows()); assertEquals(1, count(12));
    }

    @Test
    void failedCommentCleanupRollsBackTheAlreadyDeletedPost() {
        comments.createComment(new LoginUser(3), 12, dto());
        failCommentDelete = true;
        assertThrows(BusinessException.class, () -> posts.deletePost(12, new LoginUser(3)));
        assertEquals(1, commentRows()); assertEquals(1, count(12)); assertEquals(4, count(13));
    }

    @Test
    void atomicDecrementChecksTheCurrentPostVisibility() {
        comments.createComment(new LoginUser(3), 12, dto());
        var mapper = context.getBean(PostMapper.class);
        jdbc.update("UPDATE post SET moderation_status=0 WHERE post_id=12");
        assertEquals(0, mapper.decrementCommentCount(12, 3));
        jdbc.update("UPDATE post SET status=2,moderation_status=1 WHERE post_id=12");
        assertEquals(0, mapper.decrementCommentCount(12, 9));
        assertEquals(1, count(12)); assertEquals(1, commentRows());
    }

    private static <T> T unused(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> { throw new UnsupportedOperationException(method.getName()); }));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Config {
        @Bean PlatformTransactionManager transactionManager(DataSource dataSource) { return new DataSourceTransactionManager(dataSource); }
        @Bean SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            var factory = new MybatisSqlSessionFactoryBean();
            var configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
            factory.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
            factory.setConfiguration(configuration); factory.setDataSource(dataSource); factory.afterPropertiesSet();
            var result = factory.getObject();
            result.getConfiguration().addMapper(PostMapper.class); result.getConfiguration().addMapper(CommentMapper.class);
            result.getConfiguration().addMapper(BarMapper.class);
            result.getConfiguration().addMapper(UserMapper.class);
            result.getConfiguration().addMapper(NotificationMapper.class);
            return result;
        }
        @Bean SqlSessionTemplate sqlSessionTemplate(SqlSessionFactory factory) { return new SqlSessionTemplate(factory); }
        @Bean PostMapper postMapper(SqlSessionTemplate template) { return template.getMapper(PostMapper.class); }
        @Bean CommentMapper commentMapper(SqlSessionTemplate template) {
            var delegate = template.getMapper(CommentMapper.class);
            return (CommentMapper) Proxy.newProxyInstance(CommentMapper.class.getClassLoader(), new Class<?>[]{CommentMapper.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("delete")) {
                            if (failCommentDelete) throw new BusinessException(ErrorCode.DELETE_POST_FAILED);
                            if (missCommentDelete) { missCommentDelete = false; return 0; }
                        }
                        try { return method.invoke(delegate, args); }
                        catch (InvocationTargetException failure) { throw failure.getCause(); }
                    });
        }
        @Bean UserMapper userMapper(SqlSessionTemplate template) { return template.getMapper(UserMapper.class); }
        @Bean BarMapper barMapper(SqlSessionTemplate template) { return template.getMapper(BarMapper.class); }
        @Bean NotificationService notificationService(SqlSessionTemplate template) {
            return new NotificationService(template.getMapper(NotificationMapper.class));
        }
        @Bean CommentService commentService(CommentMapper comments, PostMapper posts, UserMapper users,
                                            NotificationService notifications, BarMapper bars) {
            return new CommentService(comments, posts, users, notifications, bars, org.mockito.Mockito.mock(org.example.onlinechat.bar.service.BarAccessService.class));
        }
        @Bean PostService postService(PostMapper posts, BarMapper bars, UserMapper users, CommentMapper comments) {
            return new PostService(posts, bars, users, comments, unused(PostLikeMapper.class), org.mockito.Mockito.mock(org.example.onlinechat.bar.service.BarAccessService.class));
        }
    }
}
