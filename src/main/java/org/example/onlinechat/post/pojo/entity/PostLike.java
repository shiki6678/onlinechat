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
    private Integer Id;
    private Integer postId;
    private Integer userId;
    private Integer version;
    private LocalDateTime createTime;
}
