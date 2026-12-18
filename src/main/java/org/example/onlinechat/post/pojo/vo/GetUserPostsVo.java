package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class GetUserPostsVo {
    private Integer postId;
    private String title;
    private LocalDateTime createTime;
    private Integer barId;
    private String barName;
    private Integer status;
    private Long count;
    private Long likeCount;
    private Boolean liked;
    private Boolean canLike;
}
