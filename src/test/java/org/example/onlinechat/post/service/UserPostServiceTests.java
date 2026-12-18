package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.GetUserPostsVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserPostServiceTests {
    @BeforeAll
    static void initializeMetadata() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "test");
        assistant.setCurrentNamespace("userPostsTest");
        TableInfoHelper.initTableInfo(assistant, Post.class);
        TableInfoHelper.initTableInfo(assistant, Bar.class);
    }

    private final UserMapper userMapper = mock(UserMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final BarMapper barMapper = mock(BarMapper.class);
    private final UserPostService service = new UserPostService(userMapper, postMapper, barMapper, new PostListLikeService(mock(org.example.onlinechat.post.mapper.PostLikeMapper.class)));

    @Test
    void paginatesOnlyNormalPostsAndBatchesBarNames() {
        User user = new User(); user.setStatus(1);
        when(userMapper.selectById(3)).thenReturn(user);
        when(postMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<Post> page = invocation.getArgument(0);
            LambdaQueryWrapper<Post> query = invocation.getArgument(1);
            assertEquals(2, page.getCurrent());
            assertEquals(20, page.getSize());
            assertEquals("post_id,title,create_time,bar_id,status,`count`,like_count", query.getSqlSelect());
            String sql = query.getSqlSegment();
            assertTrue(sql.contains("author_id ="));
            assertTrue(sql.contains("status ="));
            assertTrue(sql.endsWith("ORDER BY create_time DESC,post_id DESC"));
            assertEquals(Set.of(3, 1), Set.copyOf(query.getParamNameValuePairs().values()));
            page.setTotal(45);
            page.setRecords(List.of(post(30, 7), post(29, 8), post(28, 7)));
            return page;
        });
        when(barMapper.selectList(any(Wrapper.class))).thenAnswer(invocation -> {
            LambdaQueryWrapper<Bar> query = invocation.getArgument(0);
            assertEquals("bar_id,bar_name", query.getSqlSelect());
            assertTrue(query.getSqlSegment().contains("bar_id IN"));
            assertEquals(Set.of(7, 8), Set.copyOf(query.getParamNameValuePairs().values()));
            return List.of(bar(8, "编程吧"), bar(7, "摄影吧"));
        });

        IPage<GetUserPostsVo> result = service.getUserPosts(3, 2, null);
        assertEquals(2, result.getCurrent());
        assertEquals(20, result.getSize());
        assertEquals(45, result.getTotal());
        assertEquals(3, result.getPages());
        assertEquals(List.of(30, 29, 28), result.getRecords().stream().map(GetUserPostsVo::getPostId).toList());
        assertEquals(List.of("摄影吧", "编程吧", "摄影吧"), result.getRecords().stream().map(GetUserPostsVo::getBarName).toList());
        assertEquals("帖子30", result.getRecords().getFirst().getTitle());
        assertEquals(30L, result.getRecords().getFirst().getCount());
        assertEquals(LocalDateTime.of(2026, 12, 9, 10, 0), result.getRecords().getFirst().getCreateTime());
        verify(barMapper, times(1)).selectList(any(Wrapper.class));
        verifyNoMoreInteractions(barMapper);
    }

    @Test
    void ownerQueryOnlyAllowsPublicAndHiddenStatuses() {
        User user = new User(); user.setStatus(1);
        when(userMapper.selectById(3)).thenReturn(user);
        when(postMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<Post> page = invocation.getArgument(0);
            LambdaQueryWrapper<Post> query = invocation.getArgument(1);
            assertEquals("post_id,title,create_time,bar_id,status,`count`,like_count", query.getSqlSelect());
            String sql = query.getSqlSegment();
            assertTrue(sql.contains("author_id ="));
            assertTrue(sql.contains("status IN"));
            assertTrue(sql.endsWith("ORDER BY create_time DESC,post_id DESC"));
            assertEquals(Set.of(3, 1, 2), Set.copyOf(query.getParamNameValuePairs().values()));
            List<Post> posts = Stream.of(1, 2).map(status -> {
                Post post = post(100 + status, null); post.setStatus(status); return post;
            }).toList();
            page.setTotal(posts.size()); page.setRecords(posts); return page;
        });

        IPage<GetUserPostsVo> result = service.getUserPosts(3, 1, new LoginUser(3));
        assertEquals(2, result.getTotal());
        assertEquals(List.of(1, 2), result.getRecords().stream().map(GetUserPostsVo::getStatus).toList());
        verifyNoInteractions(barMapper);
    }

    @Test
    void missingBarKeepsThePostWithAFallbackName() {
        stubPage(1, List.of(post(12, 7)));
        when(barMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        GetUserPostsVo result = service.getUserPosts(3, 1, null).getRecords().getFirst();
        assertEquals(12, result.getPostId());
        assertEquals(7, result.getBarId());
        assertEquals("未知吧", result.getBarName());
    }

    @Test
    void nullBarIdDoesNotQueryBarsOrFail() {
        stubPage(1, List.of(post(12, null)));
        GetUserPostsVo result = service.getUserPosts(3, 1, null).getRecords().getFirst();
        assertNull(result.getBarId());
        assertEquals("未知吧", result.getBarName());
        verifyNoInteractions(barMapper);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 999})
    void emptyAndOutOfRangePagesDoNotQueryBars(int page) {
        stubPage(page, List.of());
        IPage<GetUserPostsVo> result = service.getUserPosts(3, page, null);
        assertEquals(page, result.getCurrent());
        assertEquals(20, result.getSize());
        assertTrue(result.getRecords().isEmpty());
        verifyNoInteractions(barMapper);
    }

    @ParameterizedTest
    @MethodSource("invalidArguments")
    void invalidArgumentsStopBeforeQuerying(Integer userId, Integer page) {
        BusinessException error = assertThrows(BusinessException.class, () -> service.getUserPosts(userId, page, null));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.getErrorCode());
        verifyNoInteractions(userMapper, postMapper, barMapper);
    }

    static Stream<Arguments> invalidArguments() {
        return Stream.of(Arguments.of(null, 1), Arguments.of(0, 1), Arguments.of(-1, 1),
                Arguments.of(3, null), Arguments.of(3, 0), Arguments.of(3, -1));
    }

    @Test
    void missingUserIsNotAnEmptySuccessfulList() {
        BusinessException error = assertThrows(BusinessException.class, () -> service.getUserPosts(3, 1, null));
        assertEquals(ErrorCode.USER_NOT_FOUND, error.getErrorCode());
        verifyNoInteractions(postMapper, barMapper);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void unavailableUserCannotExposePosts(int status) {
        User user = new User(); user.setStatus(status);
        when(userMapper.selectById(3)).thenReturn(user);
        BusinessException error = assertThrows(BusinessException.class, () -> service.getUserPosts(3, 1, null));
        assertEquals(ErrorCode.USER_NOT_FOUND, error.getErrorCode());
        verifyNoInteractions(postMapper, barMapper);
    }

    @Test
    void preservesCounterValuesAndDefaultsLegacyNullToZero() {
        Post missingCount = post(12, 7); missingCount.setCount(null);
        Post maximum = post(13, 7); maximum.setCount(4294967295L); maximum.setLikeCount(4294967295L);
        stubPage(1, List.of(missingCount, maximum));
        when(barMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        var records = service.getUserPosts(3, 1, null).getRecords();
        assertEquals(0L, records.getFirst().getCount()); assertEquals(0L, records.getFirst().getLikeCount());
        assertEquals(4294967295L, records.getLast().getCount()); assertEquals(4294967295L, records.getLast().getLikeCount());
    }

    private void stubPage(int current, List<Post> posts) {
        User user = new User(); user.setStatus(1);
        when(userMapper.selectById(3)).thenReturn(user);
        Page<Post> result = new Page<>(current, 20, posts.size());
        result.setRecords(posts);
        when(postMapper.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(result);
    }

    private Post post(int postId, Integer barId) {
        Post post = new Post(); post.setPostId(postId); post.setBarId(barId);
        post.setTitle("帖子" + postId); post.setCreateTime(LocalDateTime.of(2026, 12, 9, 10, 0));
        post.setContent("不应出现在列表的正文");
        post.setCount((long) postId);
        return post;
    }

    private Bar bar(int barId, String barName) {
        Bar bar = new Bar(); bar.setBarId(barId); bar.setBarName(barName); return bar;
    }
}
