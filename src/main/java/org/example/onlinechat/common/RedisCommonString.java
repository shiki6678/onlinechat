package org.example.onlinechat.common;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RedisCommonString {
    /** String，后缀 {barId}:userId，仅缓存受限关系。 */
    BAR_BLACKLIST("bar:blacklist:"),

    /** Set，后缀 {postId}，成员为已点赞该帖的 userId。 */
    USER_LIKE_KEY("like:users:"),
    /** String，后缀 {postId}，值为 Redis 点赞总数。 */
    POST_LIKE_KEY("like:count:"),
    /** Hash，后缀 {postId}，field=userId，value=该用户点赞操作版本。 */
    POST_LIKE_VERSION_KEY("like:ver:"),
    /** ZSet，后缀 {userId}，member=postId，score=点赞时间毫秒值。 */
    USER_LIKED_POSTS_KEY("like:posts:"),
    /** Set，后缀 {userId}，成员为该用户关注的 targetUserId。 */
    USER_FOLLOWING_KEY("following:"),
    /** Set，后缀 {userId}，成员为关注该用户的粉丝 userId。 */
    USER_FOLLOWERS_KEY("followers:"),
    /** Hash，后缀 {userId}，field=targetUserId，value=单向关注操作版本。 */
    USER_FOLLOW_VERSION_KEY("follow:ver:"),
    /** Set，后缀 {barId}，成员为关注该吧的 userId。 */
    BAR_FOLLOWERS_KEY("bar:followers:"),
    /** Set，后缀 {userId}，成员为已关注的 barId。 */
    USER_FOLLOWED_BARS_KEY("bar:following:"),
    /** Hash，后缀 {barId}，field=userId，value=吧关注关系版本。 */
    BAR_FOLLOW_VERSION_KEY("bar:follow:ver:"),
    /** String，后缀为原始邮箱地址，值为注册验证码，存活5分钟。 */
    REGISTER_EMAIL_CODE_KEY("code:");

    private final String key;

    public String taggedKey(Integer id) {
        return key + "{" + id + "}";
    }

    public String key(String suffix) {
        return key + suffix;
    }
}
