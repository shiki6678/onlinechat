package org.example.onlinechat.post.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;


import java.time.LocalDateTime;


@Data
@AllArgsConstructor
@NoArgsConstructor
public class Comment {
    @TableId(value = "comment_id", type = IdType.AUTO)
    private Integer commentId;
    private Integer postId;
    private Integer authorId;
    private String content;
    /** 评论状态：1 正常，2 作者已删除（保留楼层占位）。 */
    private Integer status;
    /** 管理状态：1 正常，0 已屏蔽。 */
    private Integer moderationStatus;
    private LocalDateTime createTime;
    private Integer rootId;
    private Integer parentId;
    private Integer replyUserId;
    private Integer replyCount;
}
