package org.example.onlinechat.common;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RedisCommonString {

    USER_LIKE_KEY("like:users:"),//已点赞用户集合
    POST_LIKE_KEY("like:count:"),//点赞计数
    POST_LIKE_VERSION_KEY("like:ver:");//版本

    private final String key;
}
