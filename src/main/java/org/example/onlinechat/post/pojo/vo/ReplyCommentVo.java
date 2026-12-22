package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ReplyCommentVo {
    private Integer commentId;
    private Integer rootId;
    private Integer parentId;
    private String content;
    private LocalDateTime createTime;
    private Boolean canDelete;
    private Boolean canReply;

    // 回复作者
    private PostAuthorVo author;

    // 被回复用户
    private PostAuthorVo replyUser;
}
