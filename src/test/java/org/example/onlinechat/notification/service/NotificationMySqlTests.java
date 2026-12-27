package org.example.onlinechat.notification.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.pojo.vo.NotificationVo;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.MybatisPlusConfig;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.user.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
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
import java.sql.Connection;
import java.sql.DriverManager;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "verify.mysql", matches = "true")
class NotificationMySqlTests {
    private final LoginUser viewer = new LoginUser(1);
    private Connection connection;
    private SingleConnectionDataSource source;
    private JdbcTemplate jdbc;
    private NotificationService service;
    private NotificationInboxService inbox;

    @BeforeEach
    void setup() throws Exception {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
        var config = yaml.getObject();
        var env = new StandardEnvironment();
        connection = DriverManager.getConnection(
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.url")),
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.username")),
                env.resolveRequiredPlaceholders(config.getProperty("spring.datasource.password", "")));
        // 仅在当前连接创建同名临时表，所有 Mapper 和 JDBC 操作共享这条连接。
        source = new SingleConnectionDataSource(connection, true);
        jdbc = new JdbcTemplate(source);
        String ddl = Files.readString(Path.of("docs/sql/create-notification.sql"))
                .replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE");
        assertTrue(ddl.startsWith("CREATE TEMPORARY TABLE"));
        jdbc.execute(ddl);
        assertTrue(jdbc.queryForMap("SHOW CREATE TABLE notifications").get("Create Table")
                .toString().contains("CREATE TEMPORARY TABLE"));

        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
        factory.setConfiguration(new MybatisConfiguration());
        var sessionFactory = factory.getObject();
        sessionFactory.getConfiguration().addMapper(NotificationMapper.class);
        sessionFactory.getConfiguration().addMapper(UserMapper.class);
        sessionFactory.getConfiguration().addMapper(PostMapper.class);
        sessionFactory.getConfiguration().addMapper(CommentMapper.class);
        var session = new SqlSessionTemplate(sessionFactory);
        var mapper = session.getMapper(NotificationMapper.class);
        service = new NotificationService(mapper);
        inbox = new NotificationInboxService(mapper, session.getMapper(UserMapper.class),
                session.getMapper(PostMapper.class), session.getMapper(CommentMapper.class));
        for (String table : java.util.List.of("user", "post", "comment", "bar", "bar_blacklist")) {
            jdbc.execute("CREATE TEMPORARY TABLE notification_template LIKE " + table);
            jdbc.execute("CREATE TEMPORARY TABLE " + table + " LIKE notification_template");
            jdbc.execute("DROP TEMPORARY TABLE notification_template");
            assertTrue(jdbc.queryForMap("SHOW CREATE TABLE " + table).get("Create Table")
                    .toString().contains("CREATE TEMPORARY TABLE"));
        }
    }

    @AfterEach
    void close() throws Exception {
        if (connection != null) connection.close();
    }

    @Test
    void replayPreservesReadStateAndNewVersionsCreateNewNotifications() {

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

    @Test
    void readOperationsAreScopedAndPreserveFirstReadTime() {
        sendAll(service);
        var other = new LoginUser(2);
        assertEquals(3, inbox.unreadCount(viewer));
        assertEquals(1, inbox.unreadCount(other));
        assertEquals(ErrorCode.NOTIFICATION_NOT_FOUND, assertThrows(BusinessException.class,
                () -> inbox.markRead(viewer, 2L)).getErrorCode());
        assertEquals(ErrorCode.NOTIFICATION_NOT_FOUND, assertThrows(BusinessException.class,
                () -> inbox.markRead(viewer, 999L)).getErrorCode());
        inbox.markRead(viewer, 1L);
        assertEquals(2, inbox.unreadCount(viewer));
        assertNotNull(jdbc.queryForObject("SELECT read_time FROM notifications WHERE notification_id=1", String.class));
        jdbc.update("UPDATE notifications SET read_time='2025-01-01 00:00:00' WHERE notification_id=1");
        inbox.markRead(viewer, 1L);
        inbox.markAllRead(viewer);
        inbox.markAllRead(viewer);
        assertEquals(0, inbox.unreadCount(viewer));
        assertEquals(1, inbox.unreadCount(other));
        assertEquals(1, jdbc.queryForObject("SELECT YEAR(read_time)=2025 FROM notifications WHERE notification_id=1", Integer.class));
        var records = inbox.list(viewer, 1, "all").getRecords();
        assertEquals(3, records.size());
        records.forEach(n -> { assertTrue(n.isRead()); assertNotNull(n.getReadTime()); });
    }

    @Test
    void filtersBeforePagingAndBreaksTimeTiesById() {
        sendAll(service);
        for (int i = 2; i <= 22; i++) service.notifyUserFollow(3, 1, (long) i);
        jdbc.update("UPDATE notifications SET create_time='2025-01-01 00:00:00'");
        var first = inbox.list(viewer, 1, "follow");
        assertEquals(22, first.getTotal());
        assertEquals(20, first.getRecords().size());
        assertEquals(25L, first.getRecords().getFirst().getNotificationId());
        var second = inbox.list(viewer, 2, "follow");
        assertEquals(2, second.getRecords().size());
        assertEquals(4L, second.getRecords().getLast().getNotificationId());
        assertTrue(inbox.list(viewer, 3, "follow").getRecords().isEmpty());
        assertEquals(1, inbox.list(viewer, 1, "like").getTotal());
        assertEquals(1, inbox.list(viewer, 1, "comment").getTotal());
        assertEquals(24, inbox.unreadCount(viewer));
        assertThrows(BusinessException.class, () -> inbox.list(viewer, 0, "all"));
        assertThrows(BusinessException.class, () -> inbox.list(viewer, 1, "unknown"));
        assertThrows(BusinessException.class, () -> inbox.markRead(viewer, 0L));
        assertThrows(BusinessException.class, () -> inbox.unreadCount(null));
    }

    private void prepareTargets() {
        sendAll(service);
        jdbc.update("INSERT INTO user(user_id,email,username,password,status) VALUES(2,'a@example.invalid','Alice','test',1),(3,'b@example.invalid','Bob','test',1)");
        jdbc.update("INSERT INTO bar(bar_id,bar_name,create_id,status) VALUES(7,'visible',1,1)");
        jdbc.update("INSERT INTO post(post_id,bar_id,author_id,title,content,status) VALUES(100,7,1,'title','body',1)");
        jdbc.update("""
                INSERT INTO comment(comment_id,post_id,author_id,content,status,root_id,reply_count,parent_id,reply_user_id)
                VALUES(101,100,2,'root',1,NULL,1,NULL,NULL),(103,100,3,'reply',1,101,0,101,2)
                """);
    }

    private void assertUnavailable(NotificationVo item) {
        assertFalse(item.isTargetAvailable());
        assertNull(item.getPostId());
        assertNull(item.getPostTitle());
        assertNull(item.getCommentId());
        assertNull(item.getRootId());
        assertNull(item.getCommentContent());
    }

    @Test
    void blockedTargetsKeepInboxAndReadStateAndRecoverAfterUnblocking() {
        prepareTargets();
        var other = new LoginUser(2);
        var original = inbox.list(viewer, 1, "like").getRecords().getFirst();
        inbox.markRead(viewer, original.getNotificationId());
        jdbc.update("UPDATE bar SET status=0");
        var page = inbox.list(viewer, 1, "all");
        assertEquals(3, page.getTotal());
        assertEquals(2, inbox.unreadCount(viewer));
        assertEquals(1, inbox.unreadCount(other));
        assertTrue(inbox.list(viewer, 1, "follow").getRecords().getFirst().isTargetAvailable());
        assertUnavailable(inbox.list(viewer, 1, "comment").getRecords().getFirst());
        assertUnavailable(inbox.list(other, 1, "comment").getRecords().getFirst());
        var blocked = inbox.list(viewer, 1, "like").getRecords().getFirst();
        assertUnavailable(blocked);
        assertTrue(blocked.isRead());

        jdbc.update("UPDATE bar SET status=1");
        var restored = inbox.list(viewer, 1, "like").getRecords().getFirst();
        assertTrue(restored.isTargetAvailable());
        assertEquals(original.getNotificationId(), restored.getNotificationId());
        assertEquals(blocked.getReadTime(), restored.getReadTime());
        assertEquals("reply", inbox.list(other, 1, "comment").getRecords().getFirst().getCommentContent());
        assertEquals(2, inbox.unreadCount(viewer));
        jdbc.update("DELETE FROM bar");
        assertUnavailable(inbox.list(viewer, 1, "like").getRecords().getFirst());
    }

    @Test
    void targetMustStillMatchTheRecipientAndTheReplyThread() {
        prepareTargets();
        var other = new LoginUser(2);
        jdbc.update("UPDATE post SET author_id=9");
        assertUnavailable(inbox.list(viewer, 1, "comment").getRecords().getFirst());
        assertUnavailable(inbox.list(viewer, 1, "like").getRecords().getFirst());
        assertTrue(inbox.list(other, 1, "comment").getRecords().getFirst().isTargetAvailable());

        jdbc.update("UPDATE comment SET reply_user_id=9 WHERE comment_id=103");
        assertUnavailable(inbox.list(other, 1, "comment").getRecords().getFirst());
        jdbc.update("UPDATE comment SET reply_user_id=2 WHERE comment_id=103");
        jdbc.update("UPDATE comment SET post_id=999 WHERE comment_id=101");
        assertUnavailable(inbox.list(other, 1, "comment").getRecords().getFirst());
    }

    @Test
    void resolvesPublicFieldsAndHidesUnavailableTargets() {
        prepareTargets();
        var other = new LoginUser(2);
        var comment = inbox.list(viewer, 1, "comment").getRecords().getFirst();
        assertEquals("Alice", comment.getSender().getUsername());
        assertEquals("root", comment.getCommentContent());
        assertEquals("title", comment.getPostTitle());
        assertTrue(inbox.list(viewer, 1, "follow").getRecords().getFirst().isTargetAvailable());
        jdbc.update("UPDATE post SET status=2");
        assertTrue(inbox.list(viewer, 1, "like").getRecords().getFirst().isTargetAvailable());
        var hidden = inbox.list(other, 1, "comment").getRecords().getFirst();
        assertFalse(hidden.isTargetAvailable());
        assertNull(hidden.getPostTitle());
        assertNull(hidden.getCommentContent());
        assertNull(hidden.getCommentId());
        jdbc.update("UPDATE post SET status=1");
        jdbc.update("UPDATE comment SET status=2 WHERE comment_id=101");
        assertFalse(inbox.list(viewer, 1, "comment").getRecords().getFirst().isTargetAvailable());
        var reply = inbox.list(other, 1, "comment").getRecords().getFirst();
        assertEquals(101, reply.getRootId());
        assertEquals(103, reply.getCommentId());
        assertEquals("reply", reply.getCommentContent());
        jdbc.update("UPDATE comment SET status=1, moderation_status=0 WHERE comment_id=101");
        assertNull(inbox.list(viewer, 1, "comment").getRecords().getFirst().getCommentContent());
        assertTrue(inbox.list(other, 1, "comment").getRecords().getFirst().isTargetAvailable());
        jdbc.update("UPDATE comment SET moderation_status=0 WHERE comment_id=103");
        var blocked = inbox.list(other, 1, "comment").getRecords().getFirst();
        assertFalse(blocked.isTargetAvailable());
        assertNull(blocked.getCommentContent());
        jdbc.update("UPDATE comment SET moderation_status=1");
        jdbc.update("UPDATE post SET moderation_status=0");
        assertFalse(inbox.list(other, 1, "comment").getRecords().getFirst().isTargetAvailable());
        jdbc.update("UPDATE post SET moderation_status=1");
        jdbc.update("UPDATE bar SET status=0");
        assertNull(inbox.list(other, 1, "comment").getRecords().getFirst().getCommentContent());
        jdbc.update("UPDATE bar SET status=1");
        jdbc.update("UPDATE user SET status=0 WHERE user_id=3");
        var follow = inbox.list(viewer, 1, "follow").getRecords().getFirst();
        assertFalse(follow.isTargetAvailable());
        assertNull(follow.getSender());
        jdbc.update("DELETE FROM post");
        assertFalse(inbox.list(viewer, 1, "like").getRecords().getFirst().isTargetAvailable());
    }

    private void sendAll(NotificationService service) {
        service.notifyPostComment(2, 1, 100, 101);
        service.notifyCommentReply(3, 2, 100, 103, 101);
        service.notifyPostLike(2, 1, 100, 1L);
        service.notifyUserFollow(3, 1, 1L);
    }
}
