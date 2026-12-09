package org.example.onlinechat.user.pojo.vo;

import lombok.Data;

@Data
public class UserDetailVo {
    private Integer userId;
    private String username;
    private String avatar;
    private String bio;
    private Boolean canEdit;
    private PrivateInfo privateInfo;
}
