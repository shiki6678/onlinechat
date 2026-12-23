package org.example.onlinechat.notification.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.notification.enums.NotificationType;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.pojo.entity.Notification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class NotificationService {

    private final NotificationMapper notificationMapper;

    public void notifyPostComment(
            Integer senderId,
            Integer receiverId,
            Integer postId,
            Integer commentId) {

        if (!validate(senderId, receiverId, postId, commentId)) {
            return;
        }

        Notification notification = buildNotification(senderId, receiverId,
                NotificationType.POST_COMMENT, "COMMENT:" + commentId)
                .postId(postId)
                .commentId(commentId)
                .build();
        notificationMapper.insertIfAbsent(notification);
    }

    // receiverId 是被直接回复的用户，commentId 是新回复的 ID。
    public void notifyCommentReply(Integer senderId, Integer receiverId, Integer postId,
                                   Integer commentId, Integer rootId) {
        if (!validate(senderId, receiverId, postId, commentId, rootId)) {
            return;
        }

        Notification notification = buildNotification(senderId, receiverId,
                NotificationType.COMMENT_REPLY, "REPLY:" + commentId)
                .postId(postId)
                .commentId(commentId)
                .rootId(rootId)
                .build();
        notificationMapper.insertIfAbsent(notification);
    }

    public void notifyPostLike(Integer senderId, Integer receiverId, Integer postId, Long version) {
        if (!validate(senderId, receiverId, postId, version)) {
            return;
        }

        String eventKey = "LIKE:" + senderId + ":" + postId + ":" + version;
        Notification notification = buildNotification(senderId, receiverId, NotificationType.POST_LIKE, eventKey)
                .postId(postId)
                .build();
        notificationMapper.insertIfAbsent(notification);
    }

    public void notifyUserFollow(Integer senderId, Integer receiverId, Long version) {
        if (!validate(senderId, receiverId, version)) {
            return;
        }

        String eventKey = "FOLLOW:" + senderId + ":" + receiverId + ":" + version;
        Notification notification = buildNotification(senderId, receiverId, NotificationType.USER_FOLLOW, eventKey)
                .build();
        notificationMapper.insertIfAbsent(notification);
    }

    private Notification.NotificationBuilder buildNotification(Integer senderId, Integer receiverId,
                                                               NotificationType type, String eventKey) {
        return Notification.builder()
                .senderId(senderId)
                .receiverId(receiverId)
                .type(type.getCode())
                .eventKey(eventKey);
    }

    private boolean validate(Integer senderId,
                             Integer receiverId,
                             Number... params) {

        if (senderId == null || senderId <= 0 ||
                receiverId == null || receiverId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }

        for (Number param : params) {
            if (param == null || param.longValue() <= 0) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED);
            }
        }

        return !senderId.equals(receiverId);
    }

}
