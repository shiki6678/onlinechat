package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.common.exception.GlobalExceptionHandle;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.controller.RecommendController;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SuppressWarnings("unchecked")
class RecommendServiceTests {
    @BeforeAll
    static void initializeTableMetadata() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "recommendTest");
        assistant.setCurrentNamespace("recommendTest");
        for (var entity : List.of(Post.class, User.class, Bar.class)) {
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    private final PostMapper posts = mock(PostMapper.class);
    private final UserMapper users = mock(UserMapper.class);
    private final BarMapper bars = mock(BarMapper.class);
    private final RecommendService service = new RecommendService(posts, users, bars);

    @Test
    void queriesPublicPostsInStableHeatOrderAndBatchesIndependentBarAndAuthorIds() {
        when(posts.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<Post> page = invocation.getArgument(0);
            LambdaQueryWrapper<Post> query = invocation.getArgument(1);
            assertEquals(2, page.getCurrent());
            assertEquals(20, page.getSize());
            assertEquals("post_id,bar_id,author_id,title,create_time,`count`", query.getSqlSelect());
            String sql = query.getSqlSegment();
            assertTrue(sql.contains("status ="));
            assertEquals(List.of(1), List.copyOf(query.getParamNameValuePairs().values()));
            assertTrue(sql.endsWith("ORDER BY `count` DESC,create_time DESC,post_id DESC"));
            page.setTotal(43);
            page.setRecords(List.of(post(30, 3, 7), post(29, 4, 8), post(28, 3, 7)));
            return page;
        });
        when(users.selectList(any(Wrapper.class))).thenAnswer(invocation -> {
            LambdaQueryWrapper<User> query = invocation.getArgument(0);
            assertTrue(query.getSqlSegment().contains("user_id IN"));
            assertEquals(Set.of(3, 4), new HashSet<>(query.getParamNameValuePairs().values()));
            return List.of(user(4), user(3));
        });
        when(bars.selectList(any(Wrapper.class))).thenAnswer(invocation -> {
            LambdaQueryWrapper<Bar> query = invocation.getArgument(0);
            assertTrue(query.getSqlSegment().contains("bar_id IN"));
            assertEquals(Set.of(7, 8), new HashSet<>(query.getParamNameValuePairs().values()));
            return List.of(bar(8), bar(7));
        });

        var result = service.getRecommend(2);
        assertEquals(43, result.getTotal());
        assertEquals(2, result.getCurrent());
        assertEquals(3, result.getPages());
        assertEquals(List.of(30, 29, 28), result.getRecords().stream().map(vo -> vo.getPostId()).toList());
        assertEquals(List.of("吧7", "吧8", "吧7"), result.getRecords().stream().map(vo -> vo.getBarInfo().getBarName()).toList());
        assertEquals("/bar-7.png", result.getRecords().getFirst().getBarInfo().getBarAvatar());
        assertEquals(7, result.getRecords().getFirst().getBarInfo().getBarId());
        assertEquals("作者3", result.getRecords().getFirst().getAuthor().getUsername());
        verify(users, times(1)).selectList(any(Wrapper.class));
        verify(bars, times(1)).selectList(any(Wrapper.class));
        verifyNoMoreInteractions(users, bars);
    }

    @Test
    void missingRelationsKeepThePostWithSafeFallbacksAndZeroCount() {
        Post post = post(12, 3, 7); post.setCount(null);
        stubPage(List.of(post));
        when(users.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(bars.selectList(any(Wrapper.class))).thenReturn(List.of());
        var result = service.getRecommend(1).getRecords().getFirst();
        assertEquals(0L, result.getCount());
        assertEquals(7, result.getBarInfo().getBarId());
        assertEquals("未知", result.getBarInfo().getBarName());
        assertEquals(DefaultAvatarUtils.BAR_DEFAULT_AVATAR, result.getBarInfo().getBarAvatar());
        assertEquals("未知用户", result.getAuthor().getUsername());
        assertEquals(DefaultAvatarUtils.USER_DEFAULT_AVATAR, result.getAuthor().getAvatar());
    }

    @Test
    void missingAuthorIdDoesNotSkipTheBarQuery() {
        stubPage(List.of(post(12, null, 7)));
        when(bars.selectList(any(Wrapper.class))).thenReturn(List.of(bar(7)));
        assertEquals("吧7", service.getRecommend(1).getRecords().getFirst().getBarInfo().getBarName());
        verifyNoInteractions(users);
    }

    @Test
    void missingBarIdSkipsOnlyTheBarQuery() {
        stubPage(List.of(post(12, 3, null)));
        when(users.selectList(any(Wrapper.class))).thenReturn(List.of(user(3)));
        var result = service.getRecommend(1).getRecords().getFirst();
        assertEquals("作者3", result.getAuthor().getUsername());
        assertNull(result.getBarInfo().getBarId());
        verifyNoInteractions(bars);
    }

    @Test
    void emptyPageSkipsBothRelatedQueries() {
        stubPage(List.of());
        assertTrue(service.getRecommend(1).getRecords().isEmpty());
        verifyNoInteractions(users, bars);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void invalidPageDoesNotQueryAnyMapper(int page) {
        var failure = assertThrows(BusinessException.class, () -> service.getRecommend(page));
        assertEquals(ErrorCode.VALIDATION_FAILED, failure.getErrorCode());
        verifyNoInteractions(posts, users, bars);
    }

    @Test
    void controllerAcceptsPageAndSerializesNestedBarInfo() throws Exception {
        Post post = post(12, 3, 7); post.setCount(4294967295L);
        when(posts.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<Post> page = invocation.getArgument(0);
            assertEquals(2, page.getCurrent());
            page.setTotal(21); page.setRecords(List.of(post)); return page;
        });
        when(users.selectList(any(Wrapper.class))).thenReturn(List.of(user(3)));
        when(bars.selectList(any(Wrapper.class))).thenReturn(List.of(bar(7)));
        var mvc = MockMvcBuilders.standaloneSetup(new RecommendController(service))
                .setControllerAdvice(new GlobalExceptionHandle()).build();
        mvc.perform(get("/").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(2))
                .andExpect(jsonPath("$.data.records[0].count").value(4294967295L))
                .andExpect(jsonPath("$.data.records[0].barInfo.barId").value(7))
                .andExpect(jsonPath("$.data.records[0].barInfo.barName").value("吧7"))
                .andExpect(jsonPath("$.data.records[0].barInfo.barAvatar").value("/bar-7.png"));
        mvc.perform(get("/").param("page", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/").param("page", "abc")).andExpect(status().isBadRequest());
    }

    private void stubPage(List<Post> records) {
        Page<Post> page = new Page<>(1, 20, records.size()); page.setRecords(records);
        when(posts.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(page);
    }

    private static Post post(int id, Integer authorId, Integer barId) {
        Post post = new Post(); post.setPostId(id); post.setAuthorId(authorId); post.setBarId(barId);
        post.setTitle("帖子" + id); post.setCount((long) id); return post;
    }

    private static User user(int id) {
        User user = new User(); user.setUserId(id); user.setUsername("作者" + id); return user;
    }

    private static Bar bar(int id) {
        Bar bar = new Bar(); bar.setBarId(id); bar.setBarName("吧" + id); bar.setBarAvatar("/bar-" + id + ".png"); return bar;
    }
}
