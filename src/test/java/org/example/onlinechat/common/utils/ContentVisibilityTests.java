package org.example.onlinechat.common.utils;

import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.example.onlinechat.common.utils.ContentVisibility.*;
import static org.junit.jupiter.api.Assertions.*;

class ContentVisibilityTests {
    private final Bar bar = new Bar();
    private final Post post = new Post();

    ContentVisibilityTests() {
        bar.setBarId(301);
        bar.setStatus(1);
        post.setBarId(301);
        post.setAuthorId(501);
        post.setStatus(1);
        post.setModerationStatus(1);
    }

    @ParameterizedTest
    @CsvSource({
            // 吧状态、作者状态、管理状态、公开可见、作者可见
            "1,1,1,true,true", "1,2,1,false,true",
            "1,1,0,false,false", "1,2,0,false,false",
            "0,1,1,false,false", "0,2,1,false,false",
            "0,1,0,false,false", "0,2,0,false,false",
            ",1,1,false,false", "1,,1,false,false", "1,1,,false,false",
            "1,0,1,false,false", "1,1,2,false,false"
    })
    void postVisibility(Integer barStatus, Integer status, Integer moderation,
                        boolean visibleToAll, boolean visibleToAuthor) {
        bar.setStatus(barStatus);
        post.setStatus(status);
        post.setModerationStatus(moderation);
        assertEquals(Integer.valueOf(1).equals(barStatus), isBarVisible(bar));
        assertEquals(visibleToAll, isPublicPost(post, bar));
        assertEquals(visibleToAll, canReadPost(post, bar, null));
        assertEquals(visibleToAll, canReadPost(post, bar, 502));
        assertEquals(visibleToAuthor, canReadPost(post, bar, 501));
    }

    @Test
    void missingOrUnrelatedBarCannotAuthorizePost() {
        assertFalse(isBarVisible(null));
        assertFalse(isPublicPost(null, bar));
        assertFalse(canReadPost(post, null, 501));
        bar.setBarId(302);
        assertFalse(canReadPost(post, bar, 501));
        bar.setBarId(null);
        post.setBarId(null);
        assertFalse(isPublicPost(post, bar));
    }

    @Test
    void missingAuthorDoesNotMakeGuestTheOwner() {
        post.setStatus(2);
        post.setAuthorId(null);
        assertFalse(isPublicPost(post, bar));
        assertFalse(canReadPost(post, bar, 501));
    }

    @ParameterizedTest
    @CsvSource({
            // 评论状态、管理状态、有效回复数、正文可见、一级楼层占位
            "1,1,0,true,false", "1,1,3,true,false",
            "1,0,0,false,false", "1,0,3,false,true",
            "2,1,0,false,false", "2,1,3,false,true",
            "2,0,0,false,false", "2,0,3,false,true",
            "1,0,,false,false", "2,1,-1,false,false",
            "1,,3,false,false", ",1,3,false,false", "0,1,3,false,false"
    })
    void repliesNeverBecomePlaceholders(Integer status, Integer moderation, Integer count,
                                       boolean visible, boolean placeholder) {
        Comment comment = new Comment();
        comment.setStatus(status);
        comment.setModerationStatus(moderation);
        comment.setReplyCount(count);
        assertEquals(visible, isCommentVisible(comment));
        assertEquals(placeholder, isRootPlaceholder(comment));
        comment.setRootId(101);
        assertEquals(visible, isCommentVisible(comment));
        assertFalse(isRootPlaceholder(comment));
    }

    @Test
    void missingCommentIsNeitherVisibleNorAPlaceholder() {
        assertFalse(isCommentVisible(null));
        assertFalse(isRootPlaceholder(null));
    }
}
