package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class GetPostCommentsVo {
    private Integer commentId;
    private Integer postId;
    private Integer authorId;
    private String content;
    private Boolean deleted;
    private Boolean canReply;
    private Boolean canDelete;
    private Integer replyCount;
    private LocalDateTime createTime;
    private PostAuthorVo author;
    // 前三条二级评论预览
    private List<ReplyCommentVo> replies = new ArrayList<>();
}
