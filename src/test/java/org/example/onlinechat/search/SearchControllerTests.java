package org.example.onlinechat.search;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.search.controller.SearchController;
import org.example.onlinechat.search.service.SearchService;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SearchControllerTests {
    private static AnnotationConfigWebApplicationContext context;
    private static MockMvc mvc;
    private static PostMapper posts;
    private static BarMapper bars;
    private static UserMapper users;

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, SearchController.class, SearchService.class, GlobalExceptionHandle.class})
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean org.example.onlinechat.post.service.PostListLikeService listLikes() { return new org.example.onlinechat.post.service.PostListLikeService(mock(org.example.onlinechat.post.mapper.PostLikeMapper.class)); }
        @Bean PostMapper postMapper() { return mock(PostMapper.class); }
        @Bean UserMapper userMapper() { return mock(UserMapper.class); }
        @Bean BarMapper barMapper() { return mock(BarMapper.class); }
    }

    @BeforeAll
    static void start() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "searchTest");
        assistant.setCurrentNamespace("searchTest");
        TableInfoHelper.initTableInfo(assistant, Post.class);
        TableInfoHelper.initTableInfo(assistant, Bar.class);
        TableInfoHelper.initTableInfo(assistant, User.class);
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Config.class);
        context.refresh();
        posts = context.getBean(PostMapper.class);
        bars = context.getBean(BarMapper.class);
        users = context.getBean(UserMapper.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterAll
    static void close() { context.close(); }

    @BeforeEach
    void resetMapper() { reset(posts, bars, users); }

    @Test
    void guestSearchesActiveUsersByNicknameWithPublicFieldsOnly() throws Exception {
        when(users.selectPage(any(), any())).thenAnswer(call -> {
            Page<User> page = call.getArgument(0);
            LambdaQueryWrapper<User> query = call.getArgument(1);
            assertEquals(2, page.getCurrent());
            assertEquals(20, page.getSize());
            assertEquals("user_id,username,avatar,bio", query.getSqlSelect().replace(" ", ""));
            String sql = query.getSqlSegment().replaceAll("#\\{[^}]+}", "?").replace(", ", ",");
            assertEquals("(status = ? AND username LIKE ? ESCAPE '!') ORDER BY create_time DESC,user_id DESC", sql);
            var params = query.getParamNameValuePairs().values();
            assertTrue(params.contains(1));
            assertTrue(params.contains("%小!_!%!!%"));
            User user = new User();
            user.setUserId(8);
            user.setUsername("小_%!");
            user.setAvatar("/avatar.png");
            user.setBio("简介");
            user.setEmail("test@example.invalid");
            user.setAge(20);
            User other = new User();
            other.setUserId(7);
            other.setUsername("小_%!2");
            page.setTotal(22);
            page.setRecords(java.util.List.of(user, other));
            return page;
        });
        mvc.perform(get("/search/user").param("keyword", " 小_%! ").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(2))
                .andExpect(jsonPath("$.data.total").value(22))
                .andExpect(jsonPath("$.data.records[0]", org.hamcrest.Matchers.aMapWithSize(4)))
                .andExpect(jsonPath("$.data.records[0].userId").value(8))
                .andExpect(jsonPath("$.data.records[0].username").value("小_%!"))
                .andExpect(jsonPath("$.data.records[0].avatar").value("/avatar.png"))
                .andExpect(jsonPath("$.data.records[0].bio").value("简介"))
                .andExpect(jsonPath("$.data.records[1].avatar").value(DefaultAvatarUtils.USER_DEFAULT_AVATAR));
        verifyNoInteractions(posts, bars);
    }

    @Test
    void emptyUserSearchDefaultsToFirstPage() throws Exception {
        when(users.selectPage(any(), any())).thenAnswer(call -> call.getArgument(0));
        mvc.perform(get("/search/user").param("keyword", "小明"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(1))
                .andExpect(jsonPath("$.data.records").isEmpty());
    }

    @Test
    void invalidUserSearchSkipsDatabase() throws Exception {
        for (var request : java.util.List.of(
                get("/search/user").param("keyword", "　"),
                get("/search/user").param("keyword", "字".repeat(51)),
                get("/search/user").param("keyword", "小明").param("page", "0"))) {
            mvc.perform(request).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        }
        verifyNoInteractions(users);
    }

    @Test
    void guestSearchesBarNamesInNewestFirstOrder() throws Exception {
        when(bars.selectPage(any(), any())).thenAnswer(call -> {
            Page<Bar> page = call.getArgument(0);
            LambdaQueryWrapper<Bar> query = call.getArgument(1);
            assertEquals(2, page.getCurrent());
            assertEquals(20, page.getSize());
            String sql = query.getSqlSegment().replaceAll("#\\{[^}]+}", "?").replace(", ", ",");
            assertEquals("(status = ? AND bar_name LIKE ? ESCAPE '!') ORDER BY create_time DESC,bar_id DESC", sql);
            assertTrue(query.getParamNameValuePairs().containsValue(1));
            assertTrue(query.getParamNameValuePairs().containsValue("%Java!%!_!!%"));
            page.setTotal(22);
            page.setRecords(java.util.List.of(
                    new Bar(8, "Java%_!!", "/bar.png", "交流", 42, null, 1, null),
                    new Bar(7, "Java%_!", " ", null, 43, null, 1, null)));
            return page;
        });
        mvc.perform(get("/search/bar").param("keyword", " Java%_! ").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(2))
                .andExpect(jsonPath("$.data.total").value(22))
                .andExpect(jsonPath("$.data.records[0].barId").value(8))
                .andExpect(jsonPath("$.data.records[0].barName").value("Java%_!!"))
                .andExpect(jsonPath("$.data.records[0].barAvatar").value("/bar.png"))
                .andExpect(jsonPath("$.data.records[0].barBio").value("交流"))
                .andExpect(jsonPath("$.data.records[0].createId").doesNotExist())
                .andExpect(jsonPath("$.data.records[1].barAvatar").value(DefaultAvatarUtils.BAR_DEFAULT_AVATAR));
        verifyNoInteractions(posts);
    }

    @Test
    void emptyBarSearchDefaultsToFirstPage() throws Exception {
        when(bars.selectPage(any(), any())).thenAnswer(call -> call.getArgument(0));
        mvc.perform(get("/search/bar").param("keyword", "Java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(1))
                .andExpect(jsonPath("$.data.records").isEmpty());
    }

    @Test
    void missingKeywordIsRejectedBySpringMvc() throws Exception {
        for (String path : java.util.List.of("/search/post", "/search/bar", "/search/user")) {
            mvc.perform(get(path))
                    .andExpect(status().isBadRequest())
                    .andExpect(result -> assertInstanceOf(MissingServletRequestParameterException.class,
                            result.getResolvedException()))
                    .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.msg").value("缺少必填参数 keyword"));
        }
        verifyNoInteractions(bars, posts, users);
    }

    @Test
    void invalidBarSearchSkipsDatabase() throws Exception {
        for (var request : java.util.List.of(
                get("/search/bar").param("keyword", ""),
                get("/search/bar").param("keyword", "　"),
                get("/search/bar").param("keyword", "字".repeat(51)),
                get("/search/bar").param("keyword", "Java").param("page", "-1"))) {
            mvc.perform(request).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        }
        verifyNoInteractions(bars, posts);
    }

    @Test
    void guestSearchUsesLiteralKeywordAndNewestPublicPosts() throws Exception {
        when(posts.selectPage(any(), any())).thenAnswer(call -> {
            Page<Post> page = call.getArgument(0);
            LambdaQueryWrapper<Post> query = call.getArgument(1);
            assertEquals(1, page.getCurrent());
            assertEquals(20, page.getSize());
            String sql = query.getSqlSegment().replaceAll("#\\{[^}]+}", "?").replace(", ", ",");
            assertEquals("(moderation_status = ? AND EXISTS (SELECT 1 FROM bar b WHERE b.bar_id = post.bar_id AND b.status = 1) "
                    + "AND status = ? AND (content LIKE ? ESCAPE '!' OR title LIKE ? ESCAPE '!')) "
                    + "ORDER BY create_time DESC,post_id DESC", sql);
            var values = query.getParamNameValuePairs().values();
            assertEquals(2, values.stream().filter(Integer.valueOf(1)::equals).count());
            assertEquals(2, values.stream().filter("%A!%!_!!\\B%"::equals).count());
            return page;
        });
        mvc.perform(get("/search/post").param("keyword", "  A%_!\\B  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1));
        verify(posts).selectPage(any(), any());
    }

    @Test
    void limitAppliesAfterTrimmingAndBeforeEscaping() throws Exception {
        when(posts.selectPage(any(), any())).thenReturn(new Page<Post>(2, 20));
        mvc.perform(get("/search/post").param("keyword", " " + "%".repeat(50) + " ").param("page", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(1));
    }

    @Test
    void invalidRequestsNeverQueryPosts() throws Exception {
        for (var request : java.util.List.of(
                get("/search/post").param("keyword", ""),
                get("/search/post").param("keyword", " \t　"),
                get("/search/post").param("keyword", "字".repeat(51)),
                get("/search/post").param("keyword", "Java").param("page", "0"))) {
            mvc.perform(request).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        }
        verifyNoInteractions(posts);
    }
}
