package org.example.onlinechat.auth.pojo.vo;

import lombok.Data;

@Data
public class CurrentUserVo {
    private Integer userId;
    private String username;
    private String avatar;
    private Integer role;
}
