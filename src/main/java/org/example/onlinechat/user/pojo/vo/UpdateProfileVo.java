package org.example.onlinechat.user.pojo.vo;

import lombok.Data;

@Data
public class UpdateProfileVo {
    private String username;
    private String bio;
    private Integer age;
    private Integer gender;
    private String avatar;
}
