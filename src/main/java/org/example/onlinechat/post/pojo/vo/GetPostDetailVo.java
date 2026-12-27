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
    private Long likeCount;
    private Boolean liked;
    /** 当前会话是否可以点赞或取消点赞。 */
    private Boolean canLike;
    private Boolean canHide;
    private Boolean canRestore;
    private Boolean canDelete;
    /** 当前会话是否为可编辑帖子的作者。 */
    private Boolean canEdit;
    /** 仅供展示管理入口，实际操作由管理服务重新鉴权。 */
    private boolean canManage;
}
