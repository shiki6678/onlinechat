package org.example.onlinechat.post.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class Post {
    @TableId(value = "post_id", type = IdType.AUTO)
    private Integer postId;
    private Integer barId;
    private Integer authorId;
    private String title;
    private String content;
    /** 作者设置的可见性：1 公开，2 仅作者可见。 */
    private Integer status;
    /** 管理状态：1 正常，0 已屏蔽。 */
    private Integer moderationStatus;
    /** 正常评论数；数据库为 INT UNSIGNED，使用 Long 接收其完整范围。 */
    @TableField("`count`")
    private Long count;
    private Long likeCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
