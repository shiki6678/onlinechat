package org.example.onlinechat.auth.pojo.vo;

import lombok.Data;

@Data
public class RegisterVo {
 private String username;
 private Integer userId;
 private String avatar;
 private Boolean authenticated;

}
