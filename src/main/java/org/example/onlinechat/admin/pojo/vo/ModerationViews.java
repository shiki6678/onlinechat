package org.example.onlinechat.admin.pojo.vo;

import java.time.LocalDateTime;

public final class ModerationViews {
    private ModerationViews() {}

    public record BarRow(Integer barId, String barName, String barAvatar, String barBio,
                         Integer createId, String ownerName, Integer status, LocalDateTime createTime) {}

    public record PostRow(Integer postId, Integer barId, String barName, Integer authorId,
                          String authorName, String title, String content, Integer status,
                          Integer moderationStatus, LocalDateTime createTime) {}

    public record CommentRow(Integer commentId, Integer postId, Integer barId, String barName,
                             Integer rootId, Integer parentId, Integer authorId, String authorName,
                             String content, Integer postStatus, Integer moderationStatus, LocalDateTime createTime) {}

    public record LogRow(Long logId, Integer operatorId, String operatorName, Integer operatorRole,
                         Integer targetType, Long targetId, Long barId, String barName, Integer actionType,
                         String beforeValue, String afterValue, String reason, LocalDateTime createTime) {}
}
