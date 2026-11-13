package org.example.onlinechat.bar.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CreateBarVo {
    private Integer barId;
    private String barName;
    private String barAvatar;
    private String barBio;


}
