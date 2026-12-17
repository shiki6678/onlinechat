package org.example.onlinechat.search;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.SecurityConfig;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.search.controller.SearchController;
import org.example.onlinechat.search.service.SearchService;
import org.example.onlinechat.user.mapper.UserMapper;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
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

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, SearchController.class, SearchService.class, GlobalExceptionHandle.class})
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean PostMapper postMapper() { return mock(PostMapper.class); }
        @Bean UserMapper userMapper() { return mock(UserMapper.class); }
        @Bean BarMapper barMapper() { return mock(BarMapper.class); }
    }

    @BeforeAll
    static void start() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "searchTest");
        assistant.setCurrentNamespace("searchTest");
        TableInfoHelper.initTableInfo(assistant, Post.class);
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Config.class);
        context.refresh();
        posts = context.getBean(PostMapper.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterAll
    static void close() { context.close(); }

    @BeforeEach
    void resetMapper() { reset(posts); }

    @Test
    void guestSearchUsesLiteralKeywordAndNewestPublicPosts() throws Exception {
        when(posts.selectPage(any(), any())).thenAnswer(call -> {
            Page<Post> page = call.getArgument(0);
            LambdaQueryWrapper<Post> query = call.getArgument(1);
            assertEquals(1, page.getCurrent());
            assertEquals(20, page.getSize());
            String sql = query.getSqlSegment().replaceAll("#\\{[^}]+}", "?").replace(", ", ",");
            assertEquals("(status = ? AND (content LIKE ? ESCAPE '!' OR title LIKE ? ESCAPE '!')) "
                    + "ORDER BY create_time DESC,post_id DESC", sql);
            var values = query.getParamNameValuePairs().values();
            assertTrue(values.contains(1));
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
                get("/search/post"),
                get("/search/post").param("keyword", " \t　"),
                get("/search/post").param("keyword", "字".repeat(51)),
                get("/search/post").param("keyword", "Java").param("page", "0"))) {
            mvc.perform(request).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        }
        verifyNoInteractions(posts);
    }
}
