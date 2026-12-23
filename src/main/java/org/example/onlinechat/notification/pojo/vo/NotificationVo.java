package org.example.onlinechat.notification.pojo.vo;

import lombok.Data;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;

import java.time.LocalDateTime;

@Data
public class NotificationVo {
    private Long notificationId;
    private Integer type;
    private boolean read;
    private LocalDateTime createTime;
    private LocalDateTime readTime;
    private PostAuthorVo sender;
    private boolean targetAvailable;
    private Integer postId;
    private String postTitle;
    private Integer commentId;
    private Integer rootId;
    private String commentContent;
}
