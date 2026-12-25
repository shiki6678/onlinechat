package org.example.onlinechat.bar.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class Bar {
    @TableId(value = "bar_id", type = IdType.AUTO)
    private Integer barId;
    private String barName;
    private String barAvatar;
    private String barBio;
    private Integer createId;
    private LocalDateTime createTime;
    private Integer status;
    private LocalDateTime updateTime;
}
