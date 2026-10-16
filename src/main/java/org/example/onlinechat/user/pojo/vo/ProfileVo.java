package org.example.onlinechat.user.pojo.vo;

import lombok.Data;

@Data
public class ProfileVo {
    private Integer userId;
    private String username;
    private String avatar;
    private String bio;
    private Integer gender;
    private Integer age;
}
