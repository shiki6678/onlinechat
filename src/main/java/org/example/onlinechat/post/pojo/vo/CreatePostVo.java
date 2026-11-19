package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CreatePostVo {
    private Integer barId;
    private Integer postId;
    private Integer authorId;
    private String title;
    private String content;
    private LocalDateTime createTime;
}
