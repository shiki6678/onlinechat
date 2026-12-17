package org.example.onlinechat.search.pojo.vo;

import lombok.Data;

@Data
public class GetSearchUserVo {
    private Integer userId;
    private String username;
    private String avatar;
    private String bio;
}
