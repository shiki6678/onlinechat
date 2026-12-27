package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.admin.mapper.ModerationLogMapper;
import org.example.onlinechat.admin.mapper.ModerationQueryMapper;
import org.example.onlinechat.admin.pojo.dto.ModerationQuery;
import org.example.onlinechat.admin.pojo.dto.UserModerationQuery;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.pojo.dto.UpdateBarDto;
import org.example.onlinechat.config.AliOSSUtils;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.mapper.BarBlacklistMapper;
import org.example.onlinechat.bar.service.BarAccessService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.MybatisPlusConfig;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import tools.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import org.springframework.session.MapSession;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import static org.mockito.Mockito.*;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "verify.mysql", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ModerationContentMySqlTests {
    @EnableTransactionManagement
    static class Transactions {}

    private final LoginUser admin = new LoginUser(1, 1);
    private final LoginUser owner = new LoginUser(2);
    private final LoginUser outsider = new LoginUser(3);
    private final ModerationStatusDto block = new ModerationStatusDto(0, "reason");
    private final ModerationStatusDto restore = new ModerationStatusDto(1, null);
    private final List<String> tables = List.of("moderation_log", "bar_blacklist", "comment", "post", "bar", "user");
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String,String> values = mock(ValueOperations.class);
    private Connection connection;
    private JdbcTemplate db;
    private AnnotationConfigApplicationContext context;
    private BarModerationService bars;
    private UserModerationService accounts;
    private final FindByIndexNameSessionRepository<MapSession> devices = mock(FindByIndexNameSessionRepository.class);

    @BeforeAll
    void start() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("test", new ClassPathResource("application.yml"))
                .forEach(env.getPropertySources()::addLast);
        connection = DriverManager.getConnection(env.getRequiredProperty("spring.datasource.url"),
                env.getRequiredProperty("spring.datasource.username"), env.getProperty("spring.datasource.password", ""));
        var source = new SingleConnectionDataSource(connection, true);
        db = new JdbcTemplate(source);
        for (String table : tables) {
            db.execute("CREATE TEMPORARY TABLE audit_template LIKE " + table);
            db.execute("CREATE TEMPORARY TABLE " + table + " LIKE audit_template");
            db.execute("DROP TEMPORARY TABLE audit_template");
            assertTrue(db.queryForMap("SHOW CREATE TABLE " + table).get("Create Table")
                    .toString().contains("CREATE TEMPORARY TABLE"));
        }

        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
        factory.setConfiguration(new MybatisConfiguration());
        var session = new SqlSessionTemplate(factory.getObject());
        context = new AnnotationConfigApplicationContext();
        for (var type : List.of(ModerationLogMapper.class, BarMapper.class, BarBlacklistMapper.class, UserMapper.class,
                PostMapper.class, CommentMapper.class, ModerationQueryMapper.class)) {
            session.getConfiguration().addMapper(type);
            context.getBeanFactory().registerSingleton(type.getSimpleName(), session.getMapper(type));
        }
        var manager = new DataSourceTransactionManager(source);
        context.registerBean(DataSourceTransactionManager.class, () -> manager);
        context.registerBean(TransactionTemplate.class, () -> new TransactionTemplate(manager));
        context.registerBean(AliOSSUtils.class, () -> new AliOSSUtils() {
            @Override public String upload(org.springframework.web.multipart.MultipartFile file) {
                return "https://example.invalid/avatar.png";
            }
        });
        context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
        context.register(Transactions.class, ModerationPermissionService.class, ModerationLogService.class,
                BarModerationService.class, PostModerationService.class, CommentModerationService.class,
                ModerationQueryService.class, UserModerationService.class, UserSessionService.class);
        context.getBeanFactory().registerSingleton("devices", devices);
        context.getBeanFactory().registerSingleton("redis", redis);
        context.register(BarBlacklistService.class, BarAccessService.class);
        context.refresh();
        accounts = context.getBean(UserModerationService.class);
        bars = context.getBean(BarModerationService.class);
    }

    @AfterAll
    void close() throws Exception {
        if (context != null) context.close();
        if (connection != null) connection.close();
    }

    @BeforeEach
    void reset() {
        org.mockito.Mockito.reset(devices);
        org.mockito.Mockito.reset(redis, values);
        when(redis.opsForValue()).thenReturn(values);
        for (String table : tables) db.update("DELETE FROM " + table);
        db.update("""
                INSERT INTO user(user_id,email,username,password,role) VALUES
                (1,'a@test.invalid','admin','x',1),(2,'b@test.invalid','owner','x',0),(3,'c@test.invalid','other','x',0)
                """);
        db.update("INSERT INTO bar(bar_id,bar_name,create_id,status) VALUES(7,'first',2,1),(8,'second',3,1)");
        db.update("INSERT INTO post(post_id,bar_id,author_id,title,content,status) VALUES(12,7,3,'test','text',2)");
    }

    @Test
    void usersAreAdminOnlyFilteredAndMasked() {
        var service = context.getBean(ModerationQueryService.class);
        var all = new UserModerationQuery(null, null, null, null, null);
        assertThrows(BusinessException.class, () -> service.users(owner, all));
        db.update("UPDATE user SET status=0 WHERE user_id=3");
        var page = service.users(admin, all);
        assertEquals(3, page.getTotal());
        assertEquals(20, page.getSize());
        var rows = page.getRecords();
        assertTrue(rows.stream().noneMatch(row -> row.maskedEmail().contains("a@")));
        assertTrue(rows.stream().filter(row -> row.role() == 1).noneMatch(row ->
                row.canBan() || row.canUnban() || row.canForceLogout()));
        var user = service.users(admin, new UserModerationQuery(1, 3, 0, 0, " oth ")).getRecords().getFirst();
        assertTrue(user.canUnban());
        assertFalse(user.canForceLogout());
        assertEquals("***@test.invalid", user.maskedEmail());
        assertEquals(0, service.users(admin, new UserModerationQuery(1, null, null, null, "%")).getTotal());
    }

    private MapSession device(String id, LoginUser user) {
        var session = new MapSession(id);
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
        return session;
    }

    @Test
    void banUnbanAndKickAreGlobalAndIdempotent() {
        when(devices.findByPrincipalName("2")).thenReturn(Map.of("phone", device("phone", owner),
                "desktop", device("desktop", owner), "stale", device("stale", outsider)));
        var result = accounts.updateStatus(2, block, admin);
        assertEquals(2, result.getRevokedCount());
        assertTrue(result.isCleanupComplete());
        verify(devices).deleteById("phone");
        verify(devices).deleteById("desktop");
        verify(devices, never()).deleteById("stale");
        assertEquals(0, number("SELECT status FROM user WHERE user_id=2"));
        assertThrows(BusinessException.class, () -> accounts.forceLogout(2, null, admin));
        when(devices.findByPrincipalName("2")).thenReturn(Map.of());
        accounts.updateStatus(2, block, admin);
        accounts.updateStatus(2, restore, admin);
        accounts.updateStatus(2, restore, admin);
        assertEquals(0, accounts.forceLogout(2, null, admin).getSessionCount());
        when(devices.findByPrincipalName("2")).thenReturn(Map.of("new", device("new", owner)));
        assertEquals(1, accounts.forceLogout(2, "test", admin).getRevokedCount());
        assertEquals(1, number("SELECT status FROM user WHERE user_id=2"));
        assertEquals(List.of(1, 2, 5), db.queryForList("SELECT action_type FROM moderation_log WHERE bar_id IS NULL "
                + "AND target_type=1 AND target_id=2 AND operator_id=1 ORDER BY log_id", Integer.class));
    }

    @Test
    void userPermissionChecksProtectAdminsAndMissingUsers() {
        db.update("UPDATE user SET role=1 WHERE user_id=3");
        for (int id : List.of(1, 3, 99)) {
            assertThrows(BusinessException.class, () -> accounts.updateStatus(id, block, admin));
            assertThrows(BusinessException.class, () -> accounts.forceLogout(id, null, admin));
        }
        assertThrows(BusinessException.class, () -> accounts.updateStatus(3, block, owner));
        assertThrows(BusinessException.class, () -> accounts.forceLogout(2, null, new LoginUser(2, 1)));
        verifyNoInteractions(devices);
    }

    @Test
    void rollbackPreservesStatusAndAllSessions() {
        when(devices.findByPrincipalName("2")).thenReturn(Map.of("phone", device("phone", owner)));
        var tx = context.getBean(TransactionTemplate.class);
        tx.executeWithoutResult(status -> {
            accounts.updateStatus(2, block, admin);
            status.setRollbackOnly();
        });
        assertEquals(0, number("SELECT count(*) FROM moderation_log"));
        db.update("INSERT INTO moderation_log(operator_id,operator_role,target_id,target_type,action_type) VALUES(1,2,2,1,5)");
        failLog(() -> accounts.updateStatus(2, block, admin));
        failLog(() -> accounts.forceLogout(2, null, admin));
        verify(devices, never()).deleteById(anyString());
        assertEquals(1, number("SELECT status FROM user WHERE user_id=2"));
    }

    @Test
    void partialCleanupCanBeRetriedBeforeUnban() {
        when(devices.findByPrincipalName("2")).thenReturn(Map.of("bad", device("bad", owner), "ok", device("ok", owner)));
        doThrow(new IllegalStateException()).doThrow(new IllegalStateException()).doNothing().when(devices).deleteById("bad");
        var result = accounts.updateStatus(2, block, admin);
        assertFalse(result.isCleanupComplete());
        assertEquals(1, result.getRevokedCount());
        assertEquals(ErrorCode.SESSION_CLEANUP_REQUIRED, assertThrows(BusinessException.class,
                () -> accounts.updateStatus(2, restore, admin)).getErrorCode());
        assertTrue(accounts.updateStatus(2, block, admin).isCleanupComplete());
        assertEquals(1, number("SELECT count(*) FROM moderation_log"));
    }

    @Test
    void scopedBlacklistChecksOwnershipAndAuditsOnlyChanges() {
        var service = context.getBean(BarBlacklistService.class);
        var access = context.getBean(BarAccessService.class);
        var global = new ModerationQuery(null, null, null, null, null, null);
        assertThrows(BusinessException.class, () -> service.list(owner, global));
        assertThrows(BusinessException.class, () -> service.update(8, 2, block, owner));
        assertThrows(BusinessException.class, () -> service.update(7, 1, block, owner));
        assertThrows(BusinessException.class, () -> service.update(7, 2, block, admin));
        service.update(7, 3, block, owner);
        verify(values).set("bar:blacklist:{7}:3", "1", java.time.Duration.ofMinutes(1));
        service.update(7, 3, block, owner);
        assertEquals(1, service.list(admin, global).getTotal());
        assertEquals(3, service.list(owner, new ModerationQuery(1,7,null,"oth",null,null)).getRecords().getFirst().userId());
        assertThrows(BusinessException.class, () -> access.requireRead(7, outsider));
        assertThrows(BusinessException.class, () -> access.requireWrite(7, 3));
        access.requireRead(8, outsider);
        access.requireRead(7, null);
        failLog(() -> service.update(7, 3, restore, admin));
        verify(redis, never()).delete(anyString());
        assertEquals(0, number("SELECT status FROM bar_blacklist"));
        service.update(7, 3, restore, admin);
        verify(redis).delete("bar:blacklist:{7}:3");
        service.update(7, 3, restore, owner);
        access.requireWrite(7, 3);
        assertEquals(0, service.list(admin, global).getTotal());
        assertEquals(List.of(3, 4), db.queryForList("SELECT action_type FROM moderation_log WHERE bar_id=7 "
                + "AND target_id=3 ORDER BY log_id", Integer.class));
        when(redis.hasKey(anyString())).thenReturn(true);
        assertThrows(BusinessException.class, () -> access.requireRead(7, outsider));
        when(redis.hasKey(anyString())).thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("offline"));
        access.requireRead(7, outsider);
    }

    private int number(String sql) {
        return db.queryForObject(sql, Integer.class);
    }

    private void failLog(Runnable operation) {
        db.execute("ALTER TABLE moderation_log ADD UNIQUE KEY reject_duplicate(target_id)");
        try {
            assertThrows(DuplicateKeyException.class, operation::run);
        } finally {
            db.execute("ALTER TABLE moderation_log DROP INDEX reject_duplicate");
        }
    }

    @Test
    void barProfileRestrictsScopeAndRecordsOnlyChangedFields() {
        var dto = new UpdateBarDto();
        dto.setBarName("first");
        dto.setBarBio("new bio");
        assertThrows(BusinessException.class, () -> bars.updateProfile(7, dto, null, outsider));
        bars.updateProfile(7, dto, null, owner);
        bars.updateProfile(7, dto, null, owner);
        assertEquals(1, number("SELECT COUNT(*) FROM moderation_log"));
        assertEquals(1, number("SELECT JSON_LENGTH(after_value) FROM moderation_log WHERE operator_role=1"));
        dto.setBarName("second");
        assertEquals(ErrorCode.BAR_NAME_ALREADY_EXISTS, assertThrows(BusinessException.class,
                () -> bars.updateProfile(7, dto, null, owner)).getErrorCode());
        dto.setBarName("changed");
        failLog(() -> bars.updateProfile(7, dto, null, admin));
        assertEquals("first", db.queryForObject("SELECT bar_name FROM bar WHERE bar_id=7", String.class));
        var file = new MockMultipartFile("avatar", "x.png", "image/png", new byte[]{1});
        bars.updateProfile(7, dto, file, admin);
        assertEquals("https://example.invalid/avatar.png",
                db.queryForObject("SELECT bar_avatar FROM bar WHERE bar_id=7", String.class));
        assertEquals(2, number("SELECT create_id FROM bar WHERE bar_id=7"));
        bars.updateStatus(7, block, admin);
        assertThrows(BusinessException.class, () -> bars.updateProfile(7, dto, null, owner));
    }

    @Test
    void ownerAndAdminShareModerationWithoutChangingAuthorVisibility() {
        var posts = context.getBean(PostModerationService.class);
        assertEquals(ErrorCode.NO_PERMISSION, assertThrows(BusinessException.class,
                () -> posts.updateStatus(12, block, outsider)).getErrorCode());
        posts.updateStatus(12, block, admin);
        posts.updateStatus(12, block, owner);
        assertEquals(1, number("SELECT COUNT(*) FROM moderation_log WHERE operator_role=2 AND action_type=23"));
        failLog(() -> posts.updateStatus(12, restore, owner));
        assertEquals(0, number("SELECT moderation_status FROM post"));
        posts.updateStatus(12, restore, owner);
        assertEquals(1, number("SELECT COUNT(*) FROM moderation_log WHERE operator_role=1 AND action_type=24"));
        assertEquals(2, number("SELECT status FROM post"));
        bars.updateStatus(7, block, admin);
        assertThrows(BusinessException.class, () -> posts.updateStatus(12, block, owner));
        posts.updateStatus(12, block, admin);
        assertEquals(0, number("SELECT moderation_status FROM post"));
    }

    @Test
    void moderateRootOnHiddenPostWithoutCascadingOrResurrectingDeletedContent() {
        var service = context.getBean(CommentModerationService.class);
        prepareThread();
        assertThrows(BusinessException.class, () -> service.updateStatus(21, block, outsider));
        service.updateStatus(21, block, owner);
        service.updateStatus(21, block, admin);
        assertCounts(1, 1);
        assertEquals(1, number("SELECT moderation_status FROM comment WHERE comment_id=22"));
        failLog(() -> service.updateStatus(21, restore, admin));
        assertCounts(1, 1);
        service.updateStatus(21, restore, admin);
        assertCounts(2, 1);
        db.update("UPDATE comment SET status=2 WHERE comment_id=21");
        assertThrows(BusinessException.class, () -> service.updateStatus(21, restore, admin));
        assertEquals(2, number("SELECT COUNT(*) FROM moderation_log"));
    }

    private void prepareThread() {
        db.update("UPDATE post SET `count`=2");
        db.update("""
                INSERT INTO comment(comment_id,post_id,author_id,content,root_id,parent_id,reply_count)
                VALUES(21,12,3,'root',NULL,NULL,1),(22,12,2,'child',21,21,0)
                """);
    }

    private void assertCounts(int total, int replies) {
        assertEquals(total, number("SELECT `count` FROM post WHERE post_id=12"));
        assertEquals(replies, number("SELECT reply_count FROM comment WHERE comment_id=21"));
    }

    @Test
    void nestedReplyUpdatesRootAndFailedAuditRollsBackBothCounters() {
        var service = context.getBean(CommentModerationService.class);
        prepareThread();
        db.update("INSERT INTO comment(comment_id,post_id,author_id,content,root_id,parent_id) VALUES(23,12,3,'nested',21,22)");
        db.update("UPDATE post SET `count`=3");
        db.update("UPDATE comment SET reply_count=2 WHERE comment_id=21");
        service.updateStatus(23, block, owner);
        service.updateStatus(23, block, owner);
        assertCounts(2, 1);
        assertEquals(0, number("SELECT reply_count FROM comment WHERE comment_id=22"));
        failLog(() -> service.updateStatus(23, restore, admin));
        assertCounts(2, 1);
        assertEquals(0, number("SELECT moderation_status FROM comment WHERE comment_id=23"));
        service.updateStatus(23, restore, admin);
        assertCounts(3, 2);
    }

    @Test
    void lastReplyCanReturnToBlockedOrDeletedRoot() {
        var service = context.getBean(CommentModerationService.class);
        prepareThread();
        service.updateStatus(21, block, admin);
        service.updateStatus(22, block, owner);
        assertCounts(0, 0);
        service.updateStatus(22, restore, owner);
        assertCounts(1, 1);
        db.update("UPDATE comment SET status=2, moderation_status=1 WHERE comment_id=21");
        service.updateStatus(22, block, admin);
        service.updateStatus(22, restore, admin);
        assertCounts(1, 1);
        assertEquals(2, number("SELECT status FROM comment WHERE comment_id=21"));
    }

    @Test
    void inconsistentRootCountRollsBackReplyAndPost() {
        prepareThread();
        db.update("UPDATE comment SET reply_count=0 WHERE comment_id=21");
        assertThrows(BusinessException.class, () ->
                context.getBean(CommentModerationService.class).updateStatus(22, block, admin));
        assertCounts(2, 0);
        assertEquals(1, number("SELECT moderation_status FROM comment WHERE comment_id=22"));
        assertEquals(0, number("SELECT COUNT(*) FROM moderation_log"));
    }

    @Test
    void listsAreScopedBeforePaginationAndHiddenTextIsNotSearchable() {
        var query = context.getBean(ModerationQueryService.class);
        var global = new ModerationQuery(null, null, null, null, null, null);
        var local = new ModerationQuery(1, 7, null, null, null, null);
        assertThrows(BusinessException.class, () -> query.bars(owner, local));
        assertThrows(BusinessException.class, () -> query.posts(owner, global));
        assertThrows(BusinessException.class, () -> query.comments(outsider, local));
        assertThrows(BusinessException.class, () -> query.logs(outsider, local));
        assertEquals(2, query.bars(admin, global).getTotal());
        prepareThread();
        assertNull(query.posts(owner, local).getRecords().getFirst().title());
        assertNull(query.comments(owner, local).getRecords().getFirst().content());
        assertEquals(0, query.posts(admin, new ModerationQuery(1, null, null, "text", null, null)).getTotal());
        db.update("UPDATE post SET status=1 WHERE post_id=12");
        for (int i=1; i<=21; i++) {
            db.update("INSERT INTO post(post_id,bar_id,author_id,title,content) VALUES(?,7,3,'100%','sample')", i+30);
        }
        db.update("INSERT INTO post(post_id,bar_id,author_id,title,content) VALUES(99,8,2,'100%','sample')");
        var second = query.posts(owner, new ModerationQuery(2, 7, 1, "%", null, null));
        assertEquals(21, second.getTotal());
        assertEquals(1, second.getRecords().size());
        assertEquals("other", second.getRecords().getFirst().authorName());
        assertEquals(23, query.posts(admin, global).getTotal());
        context.getBean(CommentModerationService.class).updateStatus(22, block, admin);
        var child = query.comments(owner, new ModerationQuery(1, 7, 0, "child", 12, null));
        assertEquals(1, child.getTotal());
        assertEquals(21, child.getRecords().getFirst().rootId());
        assertEquals("child", child.getRecords().getFirst().content());
        bars.updateStatus(8, block, admin);
        assertEquals(2, query.logs(admin, global).getTotal());
        assertEquals(1, query.logs(owner, local).getTotal());
        var log = query.logs(owner, new ModerationQuery(1, 7, null, "reason", null, 31)).getRecords().getFirst();
        assertEquals("admin", log.operatorName());
        assertEquals(22L, log.targetId());
        assertTrue(log.beforeValue().contains("moderationStatus"));
        assertEquals("first", log.barName());
        bars.updateStatus(7, block, admin);
        assertThrows(BusinessException.class, () -> query.posts(owner, local));
        assertThrows(BusinessException.class, () -> query.logs(owner, local));
        assertEquals(22, query.posts(admin, local).getTotal());
    }

    @Test
    void staleSessionOrDisabledAccountCannotWriteEvenWhenAlreadyAtTargetStatus() {
        assertEquals(ErrorCode.AUTH_REQUIRED, assertThrows(BusinessException.class,
                () -> bars.updateStatus(7, restore, new LoginUser(2, 1))).getErrorCode());
        db.update("UPDATE user SET status=0 WHERE user_id=2");
        var posts = context.getBean(PostModerationService.class);
        assertEquals(ErrorCode.NO_PERMISSION, assertThrows(BusinessException.class,
                () -> posts.updateStatus(12, restore, owner)).getErrorCode());
        assertEquals(0, number("SELECT COUNT(*) FROM moderation_log"));
    }

    @Test
    void invalidAvatarOrFailedPermissionNeverChangesProfile() {
        var dto = new UpdateBarDto();
        dto.setBarName("new");
        var file = new MockMultipartFile("avatar", "file.txt", "text/plain", new byte[]{1});
        assertEquals(ErrorCode.NO_PERMISSION, assertThrows(BusinessException.class,
                () -> bars.updateProfile(7, dto, file, outsider)).getErrorCode());
        assertEquals(ErrorCode.AVATAR_TYPE_UNSUPPORTED, assertThrows(BusinessException.class,
                () -> bars.updateProfile(7, dto, file, owner)).getErrorCode());
        assertEquals("first", db.queryForObject("SELECT bar_name FROM bar WHERE bar_id=7", String.class));
        assertEquals(0, number("SELECT COUNT(*) FROM moderation_log"));
    }

    @Test
    void onlyAdminCanBlockBarAndFailedRestoreRollsBack() {
        assertEquals(ErrorCode.NO_PERMISSION, assertThrows(BusinessException.class,
                () -> bars.updateStatus(7, block, owner)).getErrorCode());
        bars.updateStatus(7, block, admin);
        bars.updateStatus(7, block, admin);
        assertEquals(1, number("SELECT COUNT(*) FROM moderation_log WHERE action_type=12 AND operator_role=2"));
        assertEquals(1, number("SELECT moderation_status FROM post"));
        failLog(() -> bars.updateStatus(7, restore, admin));
        assertEquals(0, number("SELECT status FROM bar WHERE bar_id=7"));
        bars.updateStatus(7, restore, admin);
        assertEquals(1, number("SELECT status FROM bar WHERE bar_id=7"));
        assertEquals(2, number("SELECT COUNT(*) FROM moderation_log"));
    }
}
