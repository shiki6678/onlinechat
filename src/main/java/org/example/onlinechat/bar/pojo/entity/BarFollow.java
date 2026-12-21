package org.example.onlinechat.bar.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class BarFollow {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer userId;
    private Integer barId;
    private Integer status;
    private Long version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
