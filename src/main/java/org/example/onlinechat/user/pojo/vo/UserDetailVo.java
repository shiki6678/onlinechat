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
    /** 仅本人返回关注及互关好友计数。 */
    private Long followingCount;
    private Long friendCount;
}
