package org.example.onlinechat.admin.pojo.entity;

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
@TableName("moderation_log")
public class ModerationLog {
    @TableId(value = "log_id", type = IdType.AUTO)
    private Long logId;
    private Integer operatorId;
    private Integer operatorRole;
    private Integer targetType;
    private Long targetId;
    private Long barId;
    private Integer actionType;
    private String beforeValue;
    private String afterValue;
    private String reason;
    private LocalDateTime createTime;
}
