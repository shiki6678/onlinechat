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
    private Integer status;
    private LocalDateTime createTime;
    private Integer rootId;
    private Integer parentId;
    private Integer replyUserId;
    private Integer replyCount;
}
