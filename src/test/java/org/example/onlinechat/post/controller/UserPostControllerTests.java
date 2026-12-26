package org.example.onlinechat.post.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.service.UserPostService;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Real security/controller/service; Mapper proxies exercise query conditions against in-memory rows.
@SuppressWarnings("unchecked")
class UserPostControllerTests {
    private static AnnotationConfigWebApplicationContext context;
    private static MockMvc mvc;
    private static final List<Post> POSTS = new ArrayList<>();
    private static int userStatus;

    @BeforeAll
    static void startContext() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "userPostHttpTest");
        assistant.setCurrentNamespace("userPostHttpTest");
        TableInfoHelper.initTableInfo(assistant, Post.class);
        TableInfoHelper.initTableInfo(assistant, Bar.class);
        TableInfoHelper.initTableInfo(assistant, org.example.onlinechat.post.pojo.entity.PostLike.class);
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestConfig.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @BeforeEach
    void resetData() {
        SecurityContextHolder.clearContext();
        userStatus = 1;
        POSTS.clear();
        IntStream.rangeClosed(1, 21).forEach(id -> POSTS.add(post(id, 3, 1)));
        POSTS.add(post(990, 3, 0));
        POSTS.add(post(991, 3, 2));
        POSTS.add(post(992, 3, 3));
        POSTS.add(post(993, 9, 1));
    }

    @AfterAll
    static void closeContext() {
        if (context != null) context.close();
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 9})
    void guestAndOtherUserOnlyReceiveNormalPosts(int viewerId) throws Exception {
        MockHttpServletRequestBuilder request = get("/user/3/posts");
        if (viewerId != 0) request.session(session(viewerId));
        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.current").value(1))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.total").value(21))
                .andExpect(jsonPath("$.data.pages").value(2))
                .andExpect(jsonPath("$.data.records", hasSize(20)))
                .andExpect(jsonPath("$.data.records[0].postId").value(21))
                .andExpect(jsonPath("$.data.records[0]", aMapWithSize(10)))
                .andExpect(jsonPath("$.data.records[0].likeCount").value(0))
                .andExpect(jsonPath("$.data.records[0].count").value(21))
                .andExpect(jsonPath("$.data.records[0].barName").value("测试吧"))
                .andExpect(jsonPath("$.data.records[0].content").doesNotExist())
                .andExpect(jsonPath("$.data.records[*].status", everyItem(is(1))))
                .andExpect(jsonPath("$.data.records[0].email").doesNotExist())
                .andExpect(jsonPath("$.data.records[0].password").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 9})
    void clientCannotForgeOwnerOrChangeVisibilityAndPageSize(int viewerId) throws Exception {
        MockHttpServletRequestBuilder request = get("/user/3/posts")
                .param("viewerId", "3").param("isSelf", "true").param("canEdit", "true")
                .param("status", "3").param("authorId", "9").param("size", "100");
        if (viewerId != 0) request.session(session(viewerId));
        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(21))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.records[0].postId").value(21));
    }

    @Test
    void ownerSeesPublicAndHiddenButNotBlockedOrUnknownStatuses() throws Exception {
        mvc.perform(get("/user/3/posts").session(session(3)).param("status", "1"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.total").value(22))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.records[0].postId").value(991))
                .andExpect(jsonPath("$.data.records[0].status").value(2))
                .andExpect(jsonPath("$.data.records[1].status").value(1))
                .andExpect(jsonPath("$.data.records[*].status", everyItem(isOneOf(1, 2))));
    }

    @Test
    void sameUrlDoesNotReuseOwnerResultsForGuestOrOtherViewer() throws Exception {
        mvc.perform(get("/user/3/posts").session(session(3)))
                .andExpect(jsonPath("$.data.total").value(22));
        mvc.perform(get("/user/3/posts").session(session(9)))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.total").value(21))
                .andExpect(jsonPath("$.data.records[*].status", everyItem(is(1))));
        mvc.perform(get("/user/3/posts"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.total").value(21));
    }

    @Test
    void secondAndOutOfRangePagesKeepPageMetadata() throws Exception {
        mvc.perform(get("/user/3/posts").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(2))
                .andExpect(jsonPath("$.data.total").value(21))
                .andExpect(jsonPath("$.data.records", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].postId").value(1));
        mvc.perform(get("/user/3/posts").param("page", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(3))
                .andExpect(jsonPath("$.data.records", hasSize(0)));
    }

    @Test
    void userWithoutNormalPostsReturnsEmptySuccess() throws Exception {
        POSTS.removeIf(post -> Integer.valueOf(1).equals(post.getStatus()));
        mvc.perform(get("/user/3/posts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records", hasSize(0)));
        mvc.perform(get("/user/3/posts").session(session(3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].status").value(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void invalidUserIdReturns400(String userId) throws Exception {
        mvc.perform(get("/user/" + userId + "/posts"))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void invalidPageReturns400(String page) throws Exception {
        mvc.perform(get("/user/3/posts").param("page", page))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingTargetReturns404() throws Exception {
        mvc.perform(get("/user/999/posts"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("USER_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void unavailableTargetReturns404(int status) throws Exception {
        userStatus = status;
        mvc.perform(get("/user/3/posts"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("USER_NOT_FOUND"));
    }

    @Test
    void onlyGetIsPublicAndLegacyProfileRemainsProtected() throws Exception {
        mvc.perform(patch("/user/3/posts").with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/user/profile"))
                .andExpect(status().isUnauthorized());
    }

    private static MockHttpSession session(int userId) {
        var identity = SecurityContextHolder.createEmptyContext();
        identity.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new LoginUser(userId), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        var session = new MockHttpSession(context.getServletContext());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, identity);
        return session;
    }

    private static Post post(int postId, int authorId, int status) {
        Post post = new Post(); post.setPostId(postId); post.setAuthorId(authorId); post.setStatus(status);
        post.setCount((long) postId);
        post.setBarId(7); post.setTitle("帖子" + postId); post.setContent("不能返回的正文");
        post.setCreateTime(LocalDateTime.of(2026, 12, 9, 10, 0)); return post;
    }

    private static Object condition(LambdaQueryWrapper<Post> query, String column) {
        var matcher = Pattern.compile("\\b" + column + " = #\\{ew\\.paramNameValuePairs\\.(\\w+)\\}")
                .matcher(query.getSqlSegment());
        return matcher.find() ? query.getParamNameValuePairs().get(matcher.group(1)) : null;
    }

    private static Set<Object> statusConditions(LambdaQueryWrapper<Post> query) {
        Object exact = condition(query, "status");
        if (exact != null) return Set.of(exact);
        var in = Pattern.compile("status IN \\(([^)]+)\\)").matcher(query.getSqlSegment());
        assertTrue(in.find(), "Every viewer requires an explicit status filter");
        var parameters = Pattern.compile("#\\{ew\\.paramNameValuePairs\\.(\\w+)\\}").matcher(in.group(1));
        Set<Object> statuses = new HashSet<>();
        while (parameters.find()) statuses.add(query.getParamNameValuePairs().get(parameters.group(1)));
        assertFalse(statuses.isEmpty());
        return statuses;
    }

    private static <T> T mapper(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, UserPostController.class, GlobalExceptionHandle.class})
    static class TestConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean UserPostService service(UserMapper users, PostMapper posts, BarMapper bars) {
            return new UserPostService(users, posts, bars, new org.example.onlinechat.post.service.PostListLikeService(mapper(org.example.onlinechat.post.mapper.PostLikeMapper.class, (proxy, method, args) -> List.of())));
        }
        @Bean UserMapper users() {
            return mapper(UserMapper.class, (proxy, method, args) -> {
                if (!method.getName().equals("selectById")) throw new UnsupportedOperationException(method.getName());
                if (!Integer.valueOf(3).equals(args[0])) return null;
                User user = new User(); user.setUserId(3); user.setStatus(userStatus); return user;
            });
        }
        @Bean PostMapper posts() {
            return mapper(PostMapper.class, (proxy, method, args) -> {
                if (!method.getName().equals("selectPage")) throw new UnsupportedOperationException(method.getName());
                Page<Post> page = (Page<Post>) args[0];
                LambdaQueryWrapper<Post> query = (LambdaQueryWrapper<Post>) args[1];
                Object authorId = condition(query, "author_id");
                assertEquals(1, condition(query, "moderation_status"));
                assertNotNull(authorId, "The author condition is always required");
                Set<Object> statuses = statusConditions(query);
                List<Post> matching = POSTS.stream()
                        .filter(post -> Objects.equals(post.getAuthorId(), authorId) &&
                                statuses.contains(post.getStatus()))
                        .sorted(Comparator.comparing(Post::getCreateTime).thenComparing(Post::getPostId).reversed())
                        .toList();
                page.setTotal(matching.size());
                int from = (int) Math.min((page.getCurrent() - 1) * page.getSize(), matching.size());
                int to = (int) Math.min(from + page.getSize(), matching.size());
                page.setRecords(matching.subList(from, to));
                return page;
            });
        }
        @Bean BarMapper bars() {
            return mapper(BarMapper.class, (proxy, method, args) -> {
                if (!method.getName().equals("selectList")) throw new UnsupportedOperationException(method.getName());
                Bar bar = new Bar(); bar.setBarId(7); bar.setBarName("测试吧"); return List.of(bar);
            });
        }
    }
}
