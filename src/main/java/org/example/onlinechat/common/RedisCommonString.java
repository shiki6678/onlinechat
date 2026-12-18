package org.example.onlinechat.common;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RedisCommonString {

    USER_LIKE_KEY("like:users:"),//已点赞该帖子用户集合
    POST_LIKE_KEY("like:count:"),//点赞计数
    POST_LIKE_VERSION_KEY("like:ver:"),//版本
    USER_LIKED_POSTS_KEY("like:posts:");//用户已赞帖子有序集合

    private final String key;
}
