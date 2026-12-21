package org.example.onlinechat.bar.pojo.vo;

import lombok.Data;


@Data
public class GetBarDetailVo {

    private Integer barId;
    private String barName;
    private String barAvatar;
    private String barBio;
    private long followerCount;
    private long postCount;
    private boolean followed;
    private boolean owner;
    private boolean canFollow;
}
