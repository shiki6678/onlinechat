package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CreateCommentVo {
    private Integer commentId;
    private String content;
    private Integer parentId;
    private LocalDateTime createTime;
}
