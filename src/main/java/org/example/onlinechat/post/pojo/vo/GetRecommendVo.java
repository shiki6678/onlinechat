package org.example.onlinechat.post.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class GetRecommendVo {
    private Integer postId;
    private Integer barId;
    private Integer authorId;
    private String title;
    private Long count;
    private Long likeCount;
    private Boolean liked;
    private Boolean canLike;
    private LocalDateTime createTime;
    private PostAuthorVo author;
    private BarInfoVo barInfo;
}
