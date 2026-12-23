package org.example.onlinechat.notification.service;

import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.notification.mapper.NotificationMapper;
import org.example.onlinechat.notification.pojo.entity.Notification;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationServiceTests {
    private final NotificationMapper mapper = mock(NotificationMapper.class);
    private final NotificationService service = new NotificationService(mapper);

    @Test
    void buildsOnlyTheFieldsRequiredByEachEvent() {
        service.notifyPostComment(2, 1, 100, 101);
        service.notifyCommentReply(3, 2, 100, 103, 101);
        service.notifyPostLike(2, 1, 100, 3000000000L);
        service.notifyUserFollow(3, 1, 5L);

        verify(mapper).insertIfAbsent(Notification.builder().senderId(2).receiverId(1).type(1)
                .postId(100).commentId(101).eventKey("COMMENT:101").build());
        verify(mapper).insertIfAbsent(Notification.builder().senderId(3).receiverId(2).type(2)
                .postId(100).commentId(103).rootId(101).eventKey("REPLY:103").build());
        verify(mapper).insertIfAbsent(Notification.builder().senderId(2).receiverId(1).type(3)
                .postId(100).eventKey("LIKE:2:100:3000000000").build());
        verify(mapper).insertIfAbsent(Notification.builder().senderId(3).receiverId(1).type(4)
                .eventKey("FOLLOW:3:1:5").build());
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void skipsSelfNotifications() {
        service.notifyPostComment(300, 300, 100, 101);
        service.notifyCommentReply(300, 300, 100, 103, 101);
        service.notifyPostLike(300, 300, 100, 1L);
        service.notifyUserFollow(300, 300, 1L);
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectsInvalidIdsAndVersionsBeforeWriting() {
        invalid(() -> service.notifyPostComment(null, 1, 100, 101));
        invalid(() -> service.notifyPostComment(2, 0, 100, 101));
        invalid(() -> service.notifyPostComment(2, 1, 100, null));
        invalid(() -> service.notifyCommentReply(3, 2, 100, 103, -1));
        invalid(() -> service.notifyPostLike(2, 1, 0, 1L));
        invalid(() -> service.notifyPostLike(2, 1, 100, null));
        invalid(() -> service.notifyUserFollow(3, 1, 0L));
        invalid(() -> service.notifyUserFollow(3, 1, null));
        verifyNoInteractions(mapper);
    }

    private void invalid(Runnable call) {
        var error = assertThrows(BusinessException.class, call::run);
        assertEquals(ErrorCode.VALIDATION_FAILED, error.getErrorCode());
    }
}
