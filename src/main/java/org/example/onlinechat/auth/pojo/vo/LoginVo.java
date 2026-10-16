package org.example.onlinechat.auth.pojo.vo;

import lombok.Data;

@Data
public class LoginVo {
    private String username;
    private Integer userId;
    private String avatar;
    private String token;
}
