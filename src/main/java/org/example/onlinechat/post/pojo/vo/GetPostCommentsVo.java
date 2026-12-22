package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class GetPostCommentsVo {
    private Integer commentId;
    private Integer postId;
    private Integer authorId;
    private String content;
    private Boolean canDelete;
    private Integer replyCount;
    private LocalDateTime createTime;
    private PostAuthorVo author;
}
