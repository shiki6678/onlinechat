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
public class PostLike {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Integer postId;
    private Integer userId;
    /** 0 未点赞，1 已点赞。取消后保留版本。 */
    private Integer status;
    private Long version;
    private LocalDateTime createTime;
}
