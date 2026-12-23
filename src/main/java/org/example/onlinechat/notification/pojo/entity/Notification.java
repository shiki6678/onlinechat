package org.example.onlinechat.notification.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("notifications")
public class Notification {
    @TableId(value = "notification_id", type = IdType.AUTO)
    private Long notificationId;
    private Integer receiverId;
    private Integer senderId;
    private Integer type;
    private Integer postId;
    private Integer commentId;
    private Integer rootId;
    private Integer isRead;
    private LocalDateTime createTime;
    private LocalDateTime readTime;
    private String eventKey;
}
