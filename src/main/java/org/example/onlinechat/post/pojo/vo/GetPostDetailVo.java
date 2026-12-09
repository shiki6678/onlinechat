package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class GetPostDetailVo {
    private Integer postId;
    private Integer barId;
    private Integer authorId;
    private String title;
    private String content;
    private LocalDateTime createTime;
    private PostAuthorVo author;
    private Integer status;
    private Boolean canHide;
    private Boolean canRestore;
    private Boolean canDelete;
}
