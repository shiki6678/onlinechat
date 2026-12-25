package org.example.onlinechat.common.utils;

import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.post.pojo.entity.Comment;
import org.example.onlinechat.post.pojo.entity.Post;

/** 普通访问场景下的可见性判断。调用方负责加载关联数据和所需的状态字段。 */
public final class ContentVisibility {
    private ContentVisibility() {}

    public static boolean isBarVisible(Bar bar) {
        return bar != null && Integer.valueOf(1).equals(bar.getStatus());
    }

    public static boolean isPublicPost(Post post, Bar bar) {
        return canReadPost(post, bar, null);
    }

    /** viewerId 为空表示游客。作者也不能查看管理屏蔽的帖子或吧。 */
    public static boolean canReadPost(Post post, Bar bar, Integer viewerId) {
        if (post == null || !isBarVisible(bar) || bar.getBarId() == null
                || !bar.getBarId().equals(post.getBarId())
                || !Integer.valueOf(1).equals(post.getModerationStatus())) {
            return false;
        }
        return Integer.valueOf(1).equals(post.getStatus())
                || (Integer.valueOf(2).equals(post.getStatus())
                    && viewerId != null && viewerId.equals(post.getAuthorId()));
    }

    /** 仅判断评论正文，调用方需先确认所属帖子可读。 */
    public static boolean isCommentVisible(Comment comment) {
        return comment != null && Integer.valueOf(1).equals(comment.getStatus())
                && Integer.valueOf(1).equals(comment.getModerationStatus());
    }

    /** 仅保留仍有有效回复的一级楼层，不展示原正文及作者信息。 */
    public static boolean isRootPlaceholder(Comment comment) {
        if (comment == null || comment.getRootId() != null
                || comment.getReplyCount() == null || comment.getReplyCount() <= 0) {
            return false;
        }
        return Integer.valueOf(2).equals(comment.getStatus())
                || Integer.valueOf(0).equals(comment.getModerationStatus());
    }
}
