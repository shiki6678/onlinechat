package org.example.onlinechat.notification.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.pojo.entity.Notification;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.example.onlinechat.notification.enums.NotificationType.COMMENT_REPLY;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationInboxServiceTests {
    private final NotificationMapper notifications = mock(NotificationMapper.class);
    private final PostMapper posts = mock(PostMapper.class);
    private final CommentMapper comments = mock(CommentMapper.class);
    private final NotificationInboxService inbox =
            new NotificationInboxService(notifications, mock(UserMapper.class), posts, comments);

    @BeforeAll
    static void initTables() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "inbox");
        for (var type : List.of(Notification.class, User.class, Post.class, Comment.class)) {
            TableInfoHelper.initTableInfo(assistant, type);
        }
    }

    private Notification reply(int postId, int commentId) {
        return Notification.builder().receiverId(2).senderId(3).type(COMMENT_REPLY.getCode())
                .postId(postId).commentId(commentId).rootId(101).build();
    }

    @Test
    void skipsCommentQueryWhenAllPostsAreUnavailable() {
        when(notifications.selectPage(any(), any())).thenReturn(
                new Page<Notification>(1, 20, 1).setRecords(List.of(reply(100, 103))));
        var item = inbox.list(new LoginUser(2), 1, "comment").getRecords().getFirst();
        assertFalse(item.isTargetAvailable());
        assertNull(item.getCommentContent());
        verifyNoInteractions(comments);
    }

    @Test
    void mixedPageOnlyExposesRepliesForTheirActualRecipient() {
        when(notifications.selectPage(any(), any())).thenReturn(
                new Page<Notification>(1, 20, 3).setRecords(List.of(reply(100, 103), reply(100, 104), reply(200, 105))));
        var post = new Post();
        post.setPostId(100);
        post.setTitle("title");
        when(posts.selectList(any())).thenReturn(List.of(post));
        var root = new Comment(101, 100, 2, "blocked", 1, 0, null, null, null, null, 2);
        var direct = new Comment(103, 100, 3, "direct", 1, 1, null, 101, 101, 2, 0);
        var nested = new Comment(104, 100, 3, "other", 1, 1, null, 101, 103, 9, 0);
        when(comments.selectList(any())).thenReturn(List.of(root, direct, nested));

        var items = inbox.list(new LoginUser(2), 1, "comment").getRecords();
        assertEquals(3, items.size());
        assertTrue(items.getFirst().isTargetAvailable());
        assertEquals("direct", items.getFirst().getCommentContent());
        for (var item : items.subList(1, 3)) {
            assertFalse(item.isTargetAvailable());
            assertNull(item.getPostTitle());
            assertNull(item.getCommentContent());
            assertNull(item.getRootId());
        }
        verify(comments).selectList(any());
    }
}
