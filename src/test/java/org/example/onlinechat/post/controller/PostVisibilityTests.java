package org.example.onlinechat.post.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.service.PostService;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Security/controller/service are real. Updates only touch isolated in-memory rows.
@SuppressWarnings("unchecked")
class PostVisibilityTests {
    private static AnnotationConfigWebApplicationContext context;
    private static MockMvc mvc;
    private static final Map<Integer, Post> POSTS = new HashMap<>();
    private static boolean concurrentChange;
    private static Integer barStatus;
    private static int updates;
    private static int likeQueries;
    private static int deletes;
    private static boolean concurrentlyDeleted;

    @BeforeAll
    static void startContext() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "postVisibilityTest");
        assistant.setCurrentNamespace("postVisibilityTest");
        TableInfoHelper.initTableInfo(assistant, Post.class);
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestConfig.class); context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    @BeforeEach
    void reset() {
        SecurityContextHolder.clearContext();
        POSTS.clear();
        barStatus = 1;
        POSTS.put(12, post(12, 3, 1));
        POSTS.get(12).setLikeCount(2L);
        likeQueries = 0;
        POSTS.put(13, post(13, 3, 1));
        POSTS.put(14, post(14, 9, 1));
        concurrentChange = false; updates = 0;
        deletes = 0; concurrentlyDeleted = false;
    }
    @AfterAll
    static void close() { if (context != null) context.close(); SecurityContextHolder.clearContext(); }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void authorCanEditPublicAndHiddenContent(int postStatus) throws Exception {
        POSTS.get(12).setStatus(postStatus);
        mvc.perform(patch("/post/12/content").session(session(3)).with(csrf())
                .contentType("application/json").content("""
                        {"title":"新标题","content":"新正文","authorId":9,"status":0,"barId":99}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1));
        assertEquals("新标题", POSTS.get(12).getTitle());
        assertEquals("新正文", POSTS.get(12).getContent());
        assertEquals(postStatus, POSTS.get(12).getStatus());
        assertEquals(3, POSTS.get(12).getAuthorId());
        assertEquals(7, POSTS.get(12).getBarId());
        assertEquals("正文13", POSTS.get(13).getContent());
    }

    @Test
    void editRequiresLoginCsrfOwnershipAndVisibleState() throws Exception {
        var body = "{\"title\":\"新标题\",\"content\":\"新正文\"}";
        mvc.perform(patch("/post/12/content").with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/post/12/content").session(session(3)).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/post/12/content").session(session(9)).with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        for (int value : new int[]{0, 2, 3}) {
            POSTS.get(12).setStatus(value);
            mvc.perform(patch("/post/12/content").session(session(9)).with(csrf()).contentType("application/json").content(body))
                    .andExpect(status().isNotFound());
        }
        POSTS.get(12).setStatus(0);
        mvc.perform(patch("/post/12/content").session(session(3)).with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isNotFound());
        assertEquals("正文12", POSTS.get(12).getContent());
    }

    @Test
    void editRejectsInvalidBodiesAndIdentifiers() throws Exception {
        for (String body : List.of("{}", "{\"title\":\" \",\"content\":\"正文\"}",
                "{\"title\":\"标题\",\"content\":\"\"}",
                "{\"title\":\"" + "字".repeat(31) + "\",\"content\":\"正文\"}",
                "{\"title\":\"标题\",\"content\":\"" + "字".repeat(1001) + "\"}", "{")) {
            mvc.perform(patch("/post/12/content").session(session(3)).with(csrf()).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(patch("/post/0/content").session(session(3)).with(csrf()).contentType("application/json")
                .content("{\"title\":\"标题\",\"content\":\"正文\"}")).andExpect(status().isBadRequest());
        mvc.perform(patch("/post/999/content").session(session(3)).with(csrf()).contentType("application/json")
                .content("{\"title\":\"标题\",\"content\":\"正文\"}")).andExpect(status().isNotFound());
    }

    @Test
    void stateChangeDuringEditRejectsWrite() throws Exception {
        concurrentChange = true;
        mvc.perform(patch("/post/12/content").session(session(3)).with(csrf()).contentType("application/json")
                .content("{\"title\":\"标题\",\"content\":\"正文\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("POST_STATE_CONFLICT"));
        assertEquals("正文12", POSTS.get(12).getContent());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3, 9})
    void publicDetailOnlyLetsTheAuthorHide(int viewerId) throws Exception {
        var request = get("/post/12");
        if (viewerId != 0) request.session(session(viewerId));
        mvc.perform(request).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.canHide").value(viewerId == 3))
                .andExpect(jsonPath("$.data.canEdit").value(viewerId == 3))
                .andExpect(jsonPath("$.data.canRestore").value(false))
                .andExpect(jsonPath("$.data.canDelete").value(viewerId == 3));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3, 9, 10})
    void likeStateUsesSessionAndSkipsGuestLookup(int viewerId) throws Exception {
        var request = get("/post/12").param("userId", "9");
        if (viewerId != 0) request.session(session(viewerId));
        mvc.perform(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.likeCount").value(2))
                .andExpect(jsonPath("$.data.liked").value(viewerId == 3 || viewerId == 9))
                .andExpect(jsonPath("$.data.canLike").value(viewerId != 0));
        assertEquals(viewerId == 0 ? 0 : 1, likeQueries);
    }

    @Test
    void editPermissionUsesSessionRatherThanQueryParameters() throws Exception {
        mvc.perform(get("/post/12").param("userId", "3").param("authorId", "3"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canEdit").value(false));
        mvc.perform(get("/post/12").session(session(9)).param("userId", "3"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canEdit").value(false));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void editableDetailAndEditEndpointAgree(int postStatus) throws Exception {
        POSTS.get(12).setStatus(postStatus);
        mvc.perform(get("/post/12").session(session(3)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canEdit").value(true));
        mvc.perform(patch("/post/12/content").session(session(3)).with(csrf())
                .contentType("application/json").content("{\"title\":\"标题\",\"content\":\"正文\"}"))
                .andExpect(status().isOk());
        assertEquals(postStatus, POSTS.get(12).getStatus());
    }

    @Test
    void hiddenAuthorSeesExistingLikeButCannotToggle() throws Exception {
        POSTS.get(12).setStatus(2);
        mvc.perform(get("/post/12").session(session(3))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.likeCount").value(2))
                .andExpect(jsonPath("$.data.canEdit").value(true))
                .andExpect(jsonPath("$.data.liked").value(true))
                .andExpect(jsonPath("$.data.canLike").value(false));
    }

    @Test
    void invisiblePostsDoNotQueryLikes() throws Exception {
        POSTS.get(12).setStatus(2);
        mvc.perform(get("/post/12").session(session(9))).andExpect(status().isNotFound());
        POSTS.get(12).setStatus(0);
        mvc.perform(get("/post/12").session(session(3))).andExpect(status().isNotFound());
        assertEquals(0, likeQueries);
    }

    @Test
    void likesAreScopedToPostAndMissingCountDefaultsToZero() throws Exception {
        mvc.perform(get("/post/13").session(session(9))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.likeCount").value(0))
                .andExpect(jsonPath("$.data.liked").value(false))
                .andExpect(jsonPath("$.data.canLike").value(true));
    }

    @Test
    void hideOnlyChangesTheTargetAndKeepsTheOwnerDetailReadable() throws Exception {
        mvc.perform(patch("/post/12").session(session(3)).with(csrf())
                        .param("authorId", "9").param("status", "0"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1));
        assertEquals(2, POSTS.get(12).getStatus());
        assertEquals(1, POSTS.get(13).getStatus());
        assertEquals(1, POSTS.get(14).getStatus());
        assertEquals("正文12", POSTS.get(12).getContent());
        assertEquals(3, POSTS.size(), "Hiding must not remove the row");
        mvc.perform(get("/post/12").session(session(3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.canHide").value(false))
                .andExpect(jsonPath("$.data.canRestore").value(true))
                .andExpect(jsonPath("$.data.canDelete").value(true))
                .andExpect(jsonPath("$.data.content").value("正文12"));
        mvc.perform(get("/post/12")).andExpect(status().isNotFound());
        mvc.perform(get("/post/12").session(session(9))).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 9})
    void hiddenDetailIsNotPublic(int viewerId) throws Exception {
        POSTS.get(12).setStatus(2);
        var request = get("/post/12");
        if (viewerId != 0) request.session(session(viewerId));
        mvc.perform(request).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("POST_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3})
    void blockedAndUnknownStatusesAreNotVisibleEvenToOwner(int postStatus) throws Exception {
        POSTS.get(12).setStatus(postStatus);
        for (int viewerId : new int[]{0, 3, 9}) {
            var request = get("/post/12");
            if (viewerId != 0) request.session(session(viewerId));
            mvc.perform(request).andExpect(status().isNotFound());
        }
    }

    @Test
    void ownerCannotViewANullStatus() throws Exception {
        POSTS.get(12).setStatus(null);
        mvc.perform(get("/post/12").session(session(3))).andExpect(status().isNotFound());
    }

    @Test
    void nonAuthorCannotHide() throws Exception {
        mvc.perform(patch("/post/12").session(session(9)).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("NO_PERMISSION"));
        assertEquals(0, updates);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2, 3})
    void hideCannotModifyNonPublicPosts(int postStatus) throws Exception {
        POSTS.get(12).setStatus(postStatus);
        mvc.perform(patch("/post/12").session(session(3)).with(csrf()))
                .andExpect(status().isNotFound());
        assertEquals(0, updates);
        assertEquals(postStatus, POSTS.get(12).getStatus());
    }

    @Test
    void authenticationAndCsrfAreBothRequired() throws Exception {
        mvc.perform(patch("/post/12").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(patch("/post/12").session(session(3)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CSRF_INVALID"));
        assertEquals(0, updates);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void invalidIdsFailBeforeUpdating(String id) throws Exception {
        mvc.perform(patch("/post/" + id).session(session(3)).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(get("/post/" + id)).andExpect(status().isBadRequest());
        assertEquals(0, updates);
    }

    @Test
    void missingPostDoesNotUpdateAnything() throws Exception {
        mvc.perform(patch("/post/999").session(session(3)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(get("/post/999")).andExpect(status().isNotFound());
        assertEquals(0, updates);
    }

    @Test
    void aConcurrentStatusChangeCannotBeOverwrittenOrReportedAsSuccess() throws Exception {
        concurrentChange = true;
        mvc.perform(patch("/post/12").session(session(3)).with(csrf()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errorCode").value("UPDATE_FAILED"));
        assertEquals(0, POSTS.get(12).getModerationStatus());
        assertEquals(1, POSTS.get(13).getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"blockedPost", "blockedBar", "missingBar", "invalidStatus"})
    void unavailablePostsRejectAllAuthorOperations(String reason) throws Exception {
        Post target = POSTS.get(12);
        switch (reason) {
            case "blockedPost" -> target.setModerationStatus(0);
            case "blockedBar" -> barStatus = 0;
            case "missingBar" -> barStatus = null;
            case "invalidStatus" -> target.setStatus(3);
        }
        var owner = session(3);
        mvc.perform(get("/post/12").session(owner)).andExpect(status().isNotFound());
        mvc.perform(patch("/post/12/content").session(owner).with(csrf())
                .contentType("application/json").content("""
                        {"title":"新标题","content":"新正文"}
                        """)).andExpect(status().isNotFound());
        mvc.perform(patch("/post/12").session(owner).with(csrf())).andExpect(status().isNotFound());
        if (!reason.equals("invalidStatus")) target.setStatus(2);
        mvc.perform(patch("/post/12/restore").session(owner).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(delete("/post/12").session(owner).with(csrf())).andExpect(status().isNotFound());
        assertEquals(0, likeQueries);
        assertEquals(0, updates);
        assertEquals(0, deletes);
        assertEquals("正文12", target.getContent());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void ownerPermanentlyDeletesOnlyTheTargetRow(int postStatus) throws Exception {
        POSTS.get(12).setStatus(postStatus);
        mvc.perform(delete("/post/12").session(session(3)).with(csrf())
                        .param("authorId", "9").param("status", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1));
        assertNull(POSTS.get(12));
        assertEquals(2, POSTS.size());
        assertEquals(1, POSTS.get(13).getStatus());
        assertEquals(1, POSTS.get(14).getStatus());
        assertEquals(1, deletes);
        assertEquals(0, updates, "Permanent deletion must not update status");
        mvc.perform(get("/post/12").session(session(3))).andExpect(status().isNotFound());
        mvc.perform(get("/post/12")).andExpect(status().isNotFound());
    }

    @Test
    void nonAuthorCannotPermanentlyDelete() throws Exception {
        mvc.perform(delete("/post/12").session(session(9)).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("NO_PERMISSION"));
        assertEquals(0, deletes);
        assertTrue(POSTS.containsKey(12));
    }

    @Test
    void permanentDeletionRequiresAuthenticationAndCsrf() throws Exception {
        mvc.perform(delete("/post/12").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(delete("/post/12").session(session(3)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CSRF_INVALID"));
        assertEquals(0, deletes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void invalidIdsCannotPermanentlyDelete(String id) throws Exception {
        mvc.perform(delete("/post/" + id).session(session(3)).with(csrf())).andExpect(status().isBadRequest());
        assertEquals(0, deletes);
    }

    @Test
    void missingOrRepeatedDeletionReturns404WithoutDeletingAnotherPost() throws Exception {
        mvc.perform(delete("/post/999").session(session(3)).with(csrf())).andExpect(status().isNotFound());
        assertEquals(0, deletes);
        mvc.perform(delete("/post/12").session(session(3)).with(csrf())).andExpect(status().isOk());
        mvc.perform(delete("/post/12").session(session(3)).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("POST_NOT_FOUND"));
        assertEquals(1, deletes);
        assertTrue(POSTS.containsKey(13));
    }

    @Test
    void concurrentModerationPreventsPermanentDeletion() throws Exception {
        concurrentChange = true;
        mvc.perform(delete("/post/12").session(session(3)).with(csrf()))
                .andExpect(status().isNotFound());
        assertEquals(0, POSTS.get(12).getModerationStatus());
        assertEquals(1, POSTS.get(12).getStatus());
    }

    @Test
    void aConcurrentDeleteDoesNotReportAnotherSuccess() throws Exception {
        concurrentlyDeleted = true;
        mvc.perform(delete("/post/12").session(session(3)).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("POST_NOT_FOUND"));
        assertTrue(POSTS.containsKey(13));
    }

    @Test
    void restoreOnlyPublishesTheTargetHiddenPostAndRefreshesPermissions() throws Exception {
        POSTS.get(12).setStatus(2);
        POSTS.get(13).setStatus(2);
        POSTS.get(14).setStatus(2);
        mvc.perform(get("/post/12").session(session(3)))
                .andExpect(jsonPath("$.data.canRestore").value(true));
        mvc.perform(patch("/post/12/restore").session(session(3)).with(csrf())
                        .param("authorId", "9").param("status", "0"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1));
        assertEquals(1, POSTS.get(12).getStatus());
        assertEquals(2, POSTS.get(13).getStatus());
        assertEquals(2, POSTS.get(14).getStatus());
        assertEquals("正文12", POSTS.get(12).getContent());
        assertEquals(3, POSTS.size());
        assertEquals(0, deletes);
        mvc.perform(get("/post/12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.canRestore").value(false));
        mvc.perform(get("/post/12").session(session(3)))
                .andExpect(jsonPath("$.data.canHide").value(true))
                .andExpect(jsonPath("$.data.canRestore").value(false))
                .andExpect(jsonPath("$.data.canDelete").value(true));
    }

    @Test
    void onlyTheAuthorCanRestore() throws Exception {
        POSTS.get(12).setStatus(2);
        mvc.perform(patch("/post/12/restore").session(session(9)).with(csrf())
                        .param("authorId", "3").param("canRestore", "true"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("NO_PERMISSION"));
        assertEquals(0, updates);
        assertEquals(2, POSTS.get(12).getStatus());
    }

    @Test
    void restoreRequiresAuthenticationAndCsrf() throws Exception {
        POSTS.get(12).setStatus(2);
        mvc.perform(patch("/post/12/restore").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(patch("/post/12/restore").session(session(3)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CSRF_INVALID"));
        assertEquals(0, updates);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3})
    void blockedOrUnknownStatusesCannotBeRestoredByOwner(int postStatus) throws Exception {
        POSTS.get(12).setStatus(postStatus);
        mvc.perform(patch("/post/12/restore").session(session(3)).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("POST_NOT_FOUND"));
        assertEquals(0, updates);
        assertEquals(postStatus, POSTS.get(12).getStatus());
    }

    @Test
    void nullStatusCannotBeRestored() throws Exception {
        POSTS.get(12).setStatus(null);
        mvc.perform(patch("/post/12/restore").session(session(3)).with(csrf()))
                .andExpect(status().isNotFound());
        assertEquals(0, updates);
    }

    @Test
    void restoringAnAlreadyPublicPostIsAConflictWithoutAnotherWrite() throws Exception {
        mvc.perform(patch("/post/12/restore").session(session(3)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("POST_STATE_CONFLICT"));
        assertEquals(0, updates);
        POSTS.get(12).setStatus(2);
        mvc.perform(patch("/post/12/restore").session(session(3)).with(csrf())).andExpect(status().isOk());
        mvc.perform(patch("/post/12/restore").session(session(3)).with(csrf())).andExpect(status().isConflict());
        assertEquals(1, updates);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void invalidIdsCannotRestore(String id) throws Exception {
        mvc.perform(patch("/post/" + id + "/restore").session(session(3)).with(csrf()))
                .andExpect(status().isBadRequest());
        assertEquals(0, updates);
    }

    @Test
    void missingPostCannotRestore() throws Exception {
        mvc.perform(patch("/post/999/restore").session(session(3)).with(csrf()))
                .andExpect(status().isNotFound());
        assertEquals(0, updates);
    }

    @Test
    void concurrentModerationCannotBeOverwrittenByRestore() throws Exception {
        POSTS.get(12).setStatus(2);
        concurrentChange = true;
        mvc.perform(patch("/post/12/restore").session(session(3)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("POST_STATE_CONFLICT"));
        assertEquals(0, POSTS.get(12).getModerationStatus());
        assertEquals(1, POSTS.get(13).getStatus());
    }

    @Test
    void serviceChecksNullIdentityAndIdWithoutUpdating() {
        PostService service = context.getBean(PostService.class);
        assertEquals(ErrorCode.AUTH_REQUIRED, assertThrows(BusinessException.class,
                () -> service.restorePost(12, null)).getErrorCode());
        assertEquals(ErrorCode.VALIDATION_FAILED, assertThrows(BusinessException.class,
                () -> service.restorePost(null, new LoginUser(3))).getErrorCode());
        assertEquals(0, updates);
    }

    private static Post post(int id, int authorId, int status) {
        Post post = new Post(); post.setPostId(id); post.setAuthorId(authorId); post.setBarId(7);
        post.setModerationStatus(1);
        post.setStatus(status); post.setTitle("帖子" + id); post.setContent("正文" + id); return post;
    }
    private static MockHttpSession session(int userId) {
        var identity = SecurityContextHolder.createEmptyContext();
        identity.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new LoginUser(userId), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        var session = new MockHttpSession(context.getServletContext());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, identity); return session;
    }
    private static int condition(LambdaUpdateWrapper<Post> wrapper, String column) {
        var matcher = Pattern.compile("\\b" + column + " = #\\{ew\\.paramNameValuePairs\\.(\\w+)\\}").matcher(wrapper.getSqlSegment());
        assertTrue(matcher.find(), "Missing update condition: " + column);
        return (Integer) wrapper.getParamNameValuePairs().get(matcher.group(1));
    }
    private static <T> T mapper(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static int deleteCondition(LambdaQueryWrapper<Post> wrapper, String column) {
        var matcher = Pattern.compile("\\b" + column + " = #\\{ew\\.paramNameValuePairs\\.(\\w+)\\}").matcher(wrapper.getSqlSegment());
        assertTrue(matcher.find(), "Missing deletion condition: " + column);
        return (Integer) wrapper.getParamNameValuePairs().get(matcher.group(1));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, PostController.class, GlobalExceptionHandle.class})
    static class TestConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean PostService postService(PostMapper posts, BarMapper bars, UserMapper users, CommentMapper comments) {
            var likes = mapper(PostLikeMapper.class, (proxy, method, args) -> {
                if (!method.getName().equals("hasLiked")) throw new UnsupportedOperationException(method.getName());
                likeQueries++;
                return Integer.valueOf(12).equals(args[0]) && List.of(3, 9).contains(args[1]);
            });
            return new PostService(posts, bars, users, comments, likes, org.mockito.Mockito.mock(org.example.onlinechat.bar.service.BarAccessService.class));
        }
        // 本套件的隔离帖子没有评论；真实关联清理和回滚由临时表集成检查验证。
        @Bean CommentMapper comments() {
            return mapper(CommentMapper.class, (proxy, method, args) -> {
                if (method.getName().equals("delete")) return 0;
                throw new UnsupportedOperationException(method.getName());
            });
        }

        @Bean PostMapper posts() {
            return mapper(PostMapper.class, (proxy, method, args) -> {
                if (method.getName().equals("selectById")) return POSTS.get((Integer) args[0]);
                if (method.getName().equals("editContent")) {
                    Post post = POSTS.get((Integer) args[0]);
                    if (post != null && concurrentChange) post.setModerationStatus(0);
                    if (post == null || !post.getAuthorId().equals(args[1]) ||
                            post.getModerationStatus() != 1 || !List.of(1, 2).contains(post.getStatus())) return 0;
                    post.setTitle((String) args[2]); post.setContent((String) args[3]);
                    return 1;
                }
                if (method.getName().equals("delete")) {
                    deletes++;
                    LambdaQueryWrapper<Post> wrapper = (LambdaQueryWrapper<Post>) args[0];
                    int postId = deleteCondition(wrapper, "post_id");
                    int authorId = deleteCondition(wrapper, "author_id");
                    assertEquals(1, deleteCondition(wrapper, "moderation_status"));
                    if (concurrentlyDeleted) POSTS.remove(postId);
                    Post post = POSTS.get(postId);
                    if (post == null || !Integer.valueOf(authorId).equals(post.getAuthorId())) return 0;
                    if (concurrentChange) post.setModerationStatus(0);
                    if (post.getModerationStatus() != deleteCondition(wrapper, "moderation_status")) return 0;
                    POSTS.remove(postId); return 1;
                }
                if (!method.getName().equals("update")) throw new UnsupportedOperationException(method.getName());
                updates++;
                assertNull(args[0], "Do not write the full entity");
                LambdaUpdateWrapper<Post> wrapper = (LambdaUpdateWrapper<Post>) args[1];
                int postId = condition(wrapper, "post_id");
                int authorId = condition(wrapper, "author_id");
                int status = condition(wrapper, "status");
                assertEquals(1, condition(wrapper, "moderation_status"));
                String set = wrapper.getSqlSet();
                var matcher = Pattern.compile("status=#\\{ew\\.paramNameValuePairs\\.(\\w+)\\}").matcher(set);
                assertTrue(matcher.matches(), "Only status may be updated");
                int nextStatus = (Integer) wrapper.getParamNameValuePairs().get(matcher.group(1));
                assertTrue((status == 1 && nextStatus == 2) || (status == 2 && nextStatus == 1),
                        "Only hide 1->2 or restore 2->1 may update the row");
                Post post = POSTS.get(postId);
                if (concurrentChange) post.setModerationStatus(0);
                if (post.getModerationStatus() != condition(wrapper, "moderation_status")) return 0;
                if (post.getAuthorId() != authorId || !Integer.valueOf(status).equals(post.getStatus())) return 0;
                post.setStatus(nextStatus); return 1;
            });
        }
        @Bean UserMapper users() {
            return mapper(UserMapper.class, (proxy, method, args) -> {
                if (!method.getName().equals("selectById")) throw new UnsupportedOperationException(method.getName());
                User user = new User(); user.setUserId((Integer) args[0]); user.setStatus(1); user.setUsername("作者"); return user;
            });
        }
        @Bean BarMapper bars() {
            return mapper(BarMapper.class, (proxy, method, args) -> {
                assertEquals(7, args[0]);
                if (method.getName().equals("readStatusForShare")) return barStatus;
                if (!method.getName().equals("selectById")) throw new UnsupportedOperationException(method.getName());
                if (barStatus == null) return null;
                var bar = new Bar();
                bar.setStatus(barStatus);
                return bar;
            });
        }
    }
}
