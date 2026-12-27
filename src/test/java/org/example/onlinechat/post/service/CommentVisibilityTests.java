package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.notification.service.NotificationService;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommentVisibilityTests {
    @Test
    void mixedPageKeepsTargetHiddenEvenWhenDeletedAuthorAlsoAppearsOnAnotherRoot() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "comment-test");
        TableInfoHelper.initTableInfo(assistant, Post.class);
        TableInfoHelper.initTableInfo(assistant, Comment.class);
        TableInfoHelper.initTableInfo(assistant, User.class);
        var posts = mock(PostMapper.class);
        var comments = mock(CommentMapper.class);
        var users = mock(UserMapper.class);
        var service = new CommentService(comments, posts, users, mock(NotificationService.class), mock(BarMapper.class), org.mockito.Mockito.mock(org.example.onlinechat.bar.service.BarAccessService.class));
        var post = new Post();
        post.setStatus(1);
        when(posts.selectOne(any())).thenReturn(post);
        var deleted = new Comment(101, 12, 3, "private", 2, 1, null, null, null, null, 1);
        var normal = new Comment(102, 12, 3, "public", 1, 1, null, null, null, null, 0);
        var reply = new Comment(201, 12, 9, "reply", 1, 1, null, 101, 101, 3, 0);
        var author = new User();
        author.setUserId(3);
        author.setUsername("Alice");
        when(users.selectList(any())).thenReturn(List.of(author));
        when(comments.selectPage(any(), any())).thenAnswer(call -> {
            Page<Comment> page = call.getArgument(0);
            return page.setRecords(List.of(deleted, normal));
        }).thenAnswer(call -> {
            Page<Comment> page = call.getArgument(0);
            return page.setRecords(List.of(reply));
        });
        when(comments.selectReplyPreview(12, List.of(101))).thenReturn(List.of(reply));
        when(comments.selectOne(any())).thenReturn(deleted);

        var viewer = new LoginUser(9);
        var roots = service.getPostComments(1, 12, viewer).getRecords();
        var placeholder = roots.getFirst();
        assertTrue(placeholder.getDeleted());
        assertNull(placeholder.getContent());
        assertNull(placeholder.getAuthorId());
        assertNull(placeholder.getAuthor());
        assertFalse(placeholder.getCanReply());
        assertFalse(placeholder.getCanDelete());
        assertEquals("Alice", roots.getLast().getAuthor().getUsername());
        assertTrue(roots.getLast().getCanReply());
        var expanded = service.getReplies(1, 12, 101, viewer).getRecords();
        assertEquals(placeholder.getReplies(), expanded);
        assertNull(expanded.getFirst().getReplyUser());
        assertTrue(expanded.getFirst().getCanDelete());
        assertFalse(expanded.getFirst().getCanReply());
    }
}
