package org.example.onlinechat.post.service;

import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.GetPostDetailVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostServiceTests {
    private final PostMapper postMapper = mock(PostMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final PostService service = new PostService(
            postMapper, mock(BarMapper.class), userMapper);

    @Test
    void returnsPostWithAuthor() {
        Post post = visiblePost();
        User user = new User();
        user.setUserId(3);
        user.setUsername("作者");
        user.setAvatar("https://example.com/avatar.png");
        when(postMapper.selectById(12)).thenReturn(post);
        when(userMapper.selectById(3)).thenReturn(user);

        GetPostDetailVo result = service.getPostDetail(12);

        assertEquals(12, result.getPostId());
        assertEquals(1, result.getBarId());
        assertEquals(3, result.getAuthorId());
        assertEquals(post.getTitle(), result.getTitle());
        assertEquals(post.getContent(), result.getContent());
        assertEquals(post.getCreateTime(), result.getCreateTime());
        assertEquals(3, result.getAuthor().getUserId());
        assertEquals(user.getUsername(), result.getAuthor().getUsername());
        assertEquals(user.getAvatar(), result.getAuthor().getAvatar());
    }

    @Test
    void keepsPostReadableWhenAuthorIsMissing() {
        when(postMapper.selectById(12)).thenReturn(visiblePost());

        GetPostDetailVo result = service.getPostDetail(12);

        assertEquals(12, result.getPostId());
        assertEquals(3, result.getAuthor().getUserId());
        assertEquals("未知用户", result.getAuthor().getUsername());
        assertEquals(DefaultAvatarUtils.USER_DEFAULT_AVATAR,
                result.getAuthor().getAvatar());
    }

    @Test
    void missingPostReturnsBusinessErrorWithoutQueryingAuthor() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.getPostDetail(12));

        assertEquals(ErrorCode.POST_NOT_FOUND, error.getErrorCode());
        verifyNoInteractions(userMapper);
    }

    @Test
    void hiddenPostReturnsBusinessErrorWithoutQueryingAuthor() {
        Post post = visiblePost();
        post.setStatus(2);
        when(postMapper.selectById(12)).thenReturn(post);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.getPostDetail(12));

        assertEquals(ErrorCode.POST_NOT_FOUND, error.getErrorCode());
        verifyNoInteractions(userMapper);
    }

    private Post visiblePost() {
        Post post = new Post();
        post.setPostId(12);
        post.setBarId(1);
        post.setAuthorId(3);
        post.setStatus(1);
        post.setTitle("帖子标题");
        post.setContent("帖子正文");
        post.setCreateTime(LocalDateTime.of(2026, 12, 7, 10, 0));
        return post;
    }
}
