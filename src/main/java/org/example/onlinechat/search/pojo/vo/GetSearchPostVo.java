package org.example.onlinechat.search.pojo.vo;

import lombok.Data;
import org.example.onlinechat.post.pojo.vo.BarInfoVo;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;

import java.time.LocalDateTime;

@Data
public class GetSearchPostVo {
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
