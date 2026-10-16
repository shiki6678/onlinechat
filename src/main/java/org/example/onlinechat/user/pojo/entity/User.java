package org.example.onlinechat.user.pojo.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class User {
    private Integer userId;
    private String email;
    private String username;
    private String password;
    private String avatar;
    private Integer gender;
    private Integer age;
    private Integer status;
    private String bio;
    private LocalDateTime createTime;
    private LocalDateTime lastLogin;
}
