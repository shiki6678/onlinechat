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
    /** 仅本人返回关注、互关好友及粉丝计数。 */
    private Long followingCount;
    private Long friendCount;
    private Long followerCount;
    /** 仅本人可见，创建的吧也计入已关注的吧。 */
    private Long followedBarCount;
    private Long createdBarCount;
}
