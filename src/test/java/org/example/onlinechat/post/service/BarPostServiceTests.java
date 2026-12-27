package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.GetBarPostsVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BarPostServiceTests {
    @BeforeAll
    static void initializeTableMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "test");
        assistant.setCurrentNamespace("test");
        TableInfoHelper.initTableInfo(assistant, Post.class);
        TableInfoHelper.initTableInfo(assistant, User.class);
    }

    private final BarMapper barMapper = mock(BarMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final BarPostService service = new BarPostService(
            barMapper, postMapper, userMapper, new PostListLikeService(mock(org.example.onlinechat.post.mapper.PostLikeMapper.class)), org.mockito.Mockito.mock(org.example.onlinechat.bar.service.BarAccessService.class));

    @Test
    void batchesAuthorsAndPreservesPostOrderAndPagination() {
        stubPage(2, 45, List.of(post(30, 3), post(29, 4), post(28, 3)));
        when(userMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                user(4, "作者乙"), user(3, "作者甲")));

        IPage<GetBarPostsVo> result = service.getBarPosts(1, 2, null);

        assertEquals(2, result.getCurrent());
        assertEquals(20, result.getSize());
        assertEquals(45, result.getTotal());
        assertEquals(3, result.getPages());
        assertEquals(30L, result.getRecords().getFirst().getCount());
        assertEquals(List.of(30, 29, 28), result.getRecords().stream()
                .map(GetBarPostsVo::getPostId).toList());
        assertEquals(List.of(3, 4, 3), result.getRecords().stream()
                .map(vo -> vo.getAuthor().getUserId()).toList());
        assertEquals(List.of("作者甲", "作者乙", "作者甲"), result.getRecords().stream()
                .map(vo -> vo.getAuthor().getUsername()).toList());
        assertEquals("https://example.com/3.png",
                result.getRecords().getFirst().getAuthor().getAvatar());
        verify(userMapper, times(1)).selectList(any(Wrapper.class));
        verifyNoMoreInteractions(userMapper);
    }

    @Test
    void missingAuthorUsesFallbackWithoutDroppingPost() {
        stubPage(1, 1, List.of(post(12, 3)));
        when(userMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        GetBarPostsVo result = service.getBarPosts(1, 1, null).getRecords().getFirst();

        assertEquals(12, result.getPostId());
        assertEquals(3, result.getAuthorId());
        assertEquals(3, result.getAuthor().getUserId());
        assertEquals("未知用户", result.getAuthor().getUsername());
        assertEquals(DefaultAvatarUtils.USER_DEFAULT_AVATAR,
                result.getAuthor().getAvatar());
    }

    @Test
    void emptyPageDoesNotQueryUsers() {
        stubPage(1, 0, List.of());

        IPage<GetBarPostsVo> result = service.getBarPosts(1, 1, null);

        assertTrue(result.getRecords().isEmpty());
        assertEquals(0, result.getTotal());
        assertEquals(20, result.getSize());
        verifyNoInteractions(userMapper);
    }

    @Test
    void preservesTheUnsignedCounterRange() {
        Post post = post(12, 3); post.setCount(4294967295L);
        stubPage(1, 1, List.of(post));
        when(userMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        assertEquals(4294967295L, service.getBarPosts(1, 1, null).getRecords().getFirst().getCount());
    }

    @Test
    void blockedBarRejectsDirectPostListBeforeLoadingPosts() {
        Bar bar = new Bar();
        bar.setStatus(0);
        when(barMapper.selectById(1)).thenReturn(bar);
        var ex = assertThrows(BusinessException.class, () -> service.getBarPosts(1, 1, null));
        assertEquals(ErrorCode.BAR_NOT_FOUND, ex.getErrorCode());
        verifyNoInteractions(postMapper, userMapper);
    }

    private void stubPage(int current, long total, List<Post> posts) {
        Bar bar = new Bar();
        bar.setStatus(1);
        when(barMapper.selectById(1)).thenReturn(bar);
        Page<Post> page = new Page<>(current, 20, total);
        page.setRecords(posts);
        when(postMapper.selectPage(any(Page.class), any(Wrapper.class)))
                .thenReturn(page);
    }

    private Post post(int id, int authorId) {
        Post post = new Post();
        post.setPostId(id);
        post.setBarId(1);
        post.setAuthorId(authorId);
        post.setTitle("帖子" + id);
        post.setCount((long) id);
        return post;
    }

    private User user(int id, String name) {
        User user = new User();
        user.setUserId(id);
        user.setUsername(name);
        user.setAvatar("https://example.com/" + id + ".png");
        return user;
    }
}
