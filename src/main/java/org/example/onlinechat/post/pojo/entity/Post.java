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
    /** 帖子状态：0 管理员屏蔽，1 正常/公开，2 隐藏；本人仅查询 1/2，非本人仅查询 1。 */
    private Integer status;
    /** 正常评论数；数据库为 INT UNSIGNED，使用 Long 接收其完整范围。 */
    @TableField("`count`")
    private Long count;
    private Long likeCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
