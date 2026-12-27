package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.MybatisPlusConfig;
import org.example.onlinechat.post.controller.RecommendController;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.vo.GetRecommendVo;
import org.example.onlinechat.search.service.SearchService;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.sql.DriverManager;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RecommendServiceTests {
    private MockMvc endpoint(RecommendService service) {
        return MockMvcBuilders.standaloneSetup(new RecommendController(service))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandle())
                .build();
    }

    @Test
    void legacyRequestsDefaultToHotAndLatestIsForwarded() throws Exception {
        var service = mock(RecommendService.class);
        var mvc = endpoint(service);
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/").param("page", "2")).andExpect(status().isOk());
        mvc.perform(get("/").param("sort", "latest")).andExpect(status().isOk());
        verify(service).getRecommend(1, "hot", null);
        verify(service).getRecommend(2, "hot", null);
        verify(service).getRecommend(1, "latest", null);
    }

    @Test
    void invalidRequestsFailBeforeQueryingPosts() throws Exception {
        var posts = mock(PostMapper.class);
        var mvc = endpoint(serviceFor(posts));
        mvc.perform(get("/").param("sort", "unknown")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        mvc.perform(get("/").param("page", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/").param("page", "bad")).andExpect(status().isBadRequest());
        verifyNoInteractions(posts);
    }

    private RecommendService serviceFor(PostMapper posts) {
        return new RecommendService(posts, mock(UserMapper.class), mock(BarMapper.class),
                mock(PostListLikeService.class));
    }

    @Test
    @EnabledIfSystemProperty(named = "verify.recommend", matches = "true")
    void mysqlOrdersOnlyPublicPostsAndBreaksTiesAcrossPages() throws Exception {
        var env = new StandardEnvironment();
        new YamlPropertySourceLoader().load("recommend", new ClassPathResource("application.yml"))
                .forEach(env.getPropertySources()::addLast);
        try (var connection = DriverManager.getConnection(env.getRequiredProperty("spring.datasource.url"),
                env.getRequiredProperty("spring.datasource.username"), env.getProperty("spring.datasource.password", ""))) {
            var source = new SingleConnectionDataSource(connection, true);
            var db = new JdbcTemplate(source);
            // 同一连接内用临时表遮蔽业务表，断开连接即清理。
            for (String table : List.of("post", "bar", "bar_blacklist")) {
                db.execute("CREATE TEMPORARY TABLE recommend_template LIKE " + table);
                db.execute("CREATE TEMPORARY TABLE " + table + " LIKE recommend_template");
                db.execute("DROP TEMPORARY TABLE recommend_template");
                assertTrue(db.queryForMap("SHOW CREATE TABLE " + table).get("Create Table").toString()
                        .contains("CREATE TEMPORARY TABLE"));
            }
            db.update("INSERT INTO bar(bar_id,bar_name,create_id,status) VALUES(7,'visible',3,1),(8,'blocked',3,0)");
            var config = new MybatisConfiguration();
            config.setMapUnderscoreToCamelCase(true);
            var bean = new MybatisSqlSessionFactoryBean();
            bean.setConfiguration(config);
            bean.setDataSource(source);
            bean.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
            bean.afterPropertiesSet();
            config.addMapper(PostMapper.class);
            config.addMapper(BarMapper.class);
            config.addMapper(UserMapper.class);
            var posts = new SqlSessionTemplate(bean.getObject()).getMapper(PostMapper.class);
            var service = serviceFor(posts);

            for (int id = 1; id <= 21; id++) {
                db.update("""
                    INSERT INTO post(post_id,bar_id,author_id,title,content,status,`count`,create_time)
                    VALUES(?,7,3,'same','test',1,0,'2026-02-01')
                    """, id);
            }
            db.update("""
                INSERT INTO post(post_id,bar_id,author_id,title,content,status,moderation_status,`count`,create_time) VALUES
                (22,7,3,'popular','test',1,1,10,'2026-01-01'),
                (23,7,3,'hidden','test',2,1,99,'2026-03-01'),
                (24,7,3,'blocked test','other',1,0,99,'2026-03-01'),
                (25,8,3,'blocked bar','test',1,1,99,'2026-03-01'),
                (26,9,3,'missing','test',1,1,99,'2026-03-01'),
                (27,7,3,'blocked hidden','test',2,0,99,'2026-03-01'),
                (28,8,3,'hidden in blocked bar','test',2,1,99,'2026-03-01')
                """);
            for (String sort : List.of("hot", "latest")) {
                var first = service.getRecommend(1, sort, null);
                assertEquals(22, first.getTotal());
                assertEquals(20, first.getRecords().size());
                assertEquals(sort.equals("hot") ? 22 : 21, first.getRecords().getFirst().getPostId());
                assertEquals(sort.equals("hot") ? 3 : 2, first.getRecords().getLast().getPostId());
                var second = service.getRecommend(2, sort, null);
                assertEquals(sort.equals("hot") ? List.of(2, 1) : List.of(1, 22),
                        second.getRecords().stream().map(GetRecommendVo::getPostId).toList());
                assertTrue(service.getRecommend(3, sort, null).getRecords().isEmpty());
            }
            checkSearchAndProfileVisibility(posts, db);
        }
    }

    private void checkSearchAndProfileVisibility(PostMapper posts, JdbcTemplate db) {
        var users = mock(UserMapper.class);
        var user = new User();
        user.setStatus(1);
        when(users.selectById(3)).thenReturn(user);
        var likes = mock(PostListLikeService.class);
        var bars = mock(BarMapper.class);
        var profile = new UserPostService(users, posts, bars, likes);
        var search = new SearchService(posts, users, bars, likes);
        var author = new LoginUser(3);
        assertEquals(22, search.getPostSearch("test", 1, author).getTotal());
        assertEquals(22, profile.getUserPosts(3, 1, null).getTotal());
        var own = profile.getUserPosts(3, 1, author);
        assertEquals(23, own.getTotal());
        assertEquals(23, own.getRecords().getFirst().getPostId());

        db.update("UPDATE bar SET status=1 WHERE bar_id=8");
        assertEquals(23, search.getPostSearch("test", 1, author).getTotal());
        assertEquals(25, profile.getUserPosts(3, 1, author).getTotal());
    }
}
