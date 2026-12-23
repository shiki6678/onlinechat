package org.example.onlinechat.notification.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum NotificationType {
    POST_COMMENT(1,"评论帖子"),
    COMMENT_REPLY(2,"回复评论"),
    POST_LIKE(3,"点赞帖子"),
    USER_FOLLOW(4,"关注用户");
    private final Integer code;
    private final String description;
}
