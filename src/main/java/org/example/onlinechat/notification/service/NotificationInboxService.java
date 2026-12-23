package org.example.onlinechat.notification.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.pojo.entity.Notification;
import org.example.onlinechat.notification.pojo.vo.NotificationVo;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.example.onlinechat.notification.enums.NotificationType.*;

@Service
@RequiredArgsConstructor
public class NotificationInboxService {
    private final NotificationMapper notifications;
    private final UserMapper users;
    private final PostMapper posts;
    private final CommentMapper comments;

    private int receiverId(LoginUser viewer) {
        if (viewer == null || viewer.userId() == null || viewer.userId() <= 0) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }
        return viewer.userId();
    }

    private LambdaQueryWrapper<Notification> inbox(int receiverId) {
        return new LambdaQueryWrapper<Notification>().eq(Notification::getReceiverId, receiverId);
    }

    public long unreadCount(LoginUser viewer) {
        return notifications.selectCount(inbox(receiverId(viewer)).eq(Notification::getIsRead, 0));
    }

    @Transactional
    public void markRead(LoginUser viewer, Long id) {
        int receiver = receiverId(viewer);
        if (id == null || id <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        if (notifications.markRead(receiver, id) == 1) return;
        // 已读时保留首次阅读时间。他人的通知与不存在的通知统一返回 404。
        if (!notifications.exists(inbox(receiver).eq(Notification::getNotificationId, id))) {
            throw new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND);
        }
    }

    public void markAllRead(LoginUser viewer) {
        notifications.markAllRead(receiverId(viewer));
    }

    @Transactional(readOnly = true)
    public IPage<NotificationVo> list(LoginUser viewer, Integer page, String category) {
        int receiver = receiverId(viewer);
        if (page == null || page < 1 || category == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        var query = inbox(receiver);
        switch (category) {
            case "all" -> { }
            case "comment" -> query.in(Notification::getType, POST_COMMENT.getCode(), COMMENT_REPLY.getCode());
            case "like" -> query.eq(Notification::getType, POST_LIKE.getCode());
            case "follow" -> query.eq(Notification::getType, USER_FOLLOW.getCode());
            default -> throw new BusinessException(ErrorCode.VALIDATION_FAILED, "通知分类不正确");
        }
        query.orderByDesc(Notification::getCreateTime, Notification::getNotificationId);
        Page<Notification> result = notifications.selectPage(new Page<>(page, 20), query);
        return assemble(result, receiver);
    }

    private IPage<NotificationVo> assemble(Page<Notification> result, int receiver) {
        var senderIds = new HashSet<Integer>();
        var postIds = new HashSet<Integer>();
        var commentIds = new HashSet<Integer>();
        for (Notification n : result.getRecords()) {
            senderIds.add(n.getSenderId());
            if (n.getPostId() != null) postIds.add(n.getPostId());
            if (n.getCommentId() != null) commentIds.add(n.getCommentId());
            if (n.getRootId() != null) commentIds.add(n.getRootId());
        }
        Map<Integer, User> senders = senderIds.isEmpty() ? Map.of() :
                users.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getUserId, User::getUsername, User::getAvatar)
                        .eq(User::getStatus, 1).in(User::getUserId, senderIds))
                        .stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
        Map<Integer, Post> postMap = postIds.isEmpty() ? Map.of() :
                posts.selectList(new LambdaQueryWrapper<Post>()
                        .select(Post::getPostId, Post::getTitle, Post::getAuthorId, Post::getStatus)
                        .in(Post::getPostId, postIds))
                        .stream().collect(Collectors.toMap(Post::getPostId, Function.identity()));
        Map<Integer, Comment> commentMap = commentIds.isEmpty() ? Map.of() :
                comments.selectList(new LambdaQueryWrapper<Comment>()
                        .select(Comment::getCommentId, Comment::getPostId, Comment::getAuthorId,
                                Comment::getRootId, Comment::getStatus, Comment::getReplyCount, Comment::getContent)
                        .in(Comment::getCommentId, commentIds))
                        .stream().collect(Collectors.toMap(Comment::getCommentId, Function.identity()));

        return result.convert(n -> {
            NotificationVo vo = new NotificationVo();
            vo.setNotificationId(n.getNotificationId());
            vo.setType(n.getType());
            vo.setRead(Integer.valueOf(1).equals(n.getIsRead()));
            vo.setCreateTime(n.getCreateTime());
            vo.setReadTime(n.getReadTime());
            User sender = senders.get(n.getSenderId());
            if (sender != null) {
                PostAuthorVo author = new PostAuthorVo();
                author.setUserId(sender.getUserId());
                author.setUsername(sender.getUsername());
                author.setAvatar(sender.getAvatar() == null ? DefaultAvatarUtils.USER_DEFAULT_AVATAR : sender.getAvatar());
                vo.setSender(author);
            }
            if (USER_FOLLOW.getCode().equals(n.getType())) {
                vo.setTargetAvailable(sender != null);
            } else if (n.getPostId() != null) {
                fillTarget(vo, n, receiver, postMap.get(n.getPostId()), commentMap);
            }
            return vo;
        });
    }

    private void fillTarget(NotificationVo vo, Notification n, int receiver, Post post,
                            Map<Integer, Comment> commentMap) {
        if (post == null) return;
        boolean visible = Integer.valueOf(1).equals(post.getStatus())
                || (Integer.valueOf(2).equals(post.getStatus()) && post.getAuthorId().equals(receiver));
        if (!visible) return;

        if (!POST_LIKE.getCode().equals(n.getType())) {
            if (n.getCommentId() == null) return;
            Comment comment = commentMap.get(n.getCommentId());
            if (comment == null || !Integer.valueOf(1).equals(comment.getStatus())
                    || !n.getPostId().equals(comment.getPostId()) || !n.getSenderId().equals(comment.getAuthorId())
                    || !Objects.equals(n.getRootId(), comment.getRootId())) return;
            if (COMMENT_REPLY.getCode().equals(n.getType())) {
                if (n.getRootId() == null || !readableRoot(commentMap.get(n.getRootId()), n.getPostId())) return;
            } else if (n.getRootId() != null) return;
            vo.setCommentId(n.getCommentId());
            vo.setRootId(n.getRootId());
            vo.setCommentContent(comment.getContent());
        }
        vo.setPostId(post.getPostId());
        vo.setPostTitle(post.getTitle());
        vo.setTargetAvailable(true);
    }

    // 与评论区一致，已删除的一级评论仍有有效回复时保留占位。
    private boolean readableRoot(Comment root, Integer postId) {
        return root != null && root.getRootId() == null && postId.equals(root.getPostId())
                && (Integer.valueOf(1).equals(root.getStatus())
                || (Integer.valueOf(2).equals(root.getStatus()) && root.getReplyCount() > 0));
    }
}
