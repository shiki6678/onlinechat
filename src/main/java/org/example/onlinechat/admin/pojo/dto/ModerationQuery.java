package org.example.onlinechat.admin.pojo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 不接收操作人或角色。status 是管理状态，postId 用于按帖查评论。 */
public record ModerationQuery(@Positive Integer page, @Positive Integer barId,
                              @Min(0) @Max(1) Integer status, @Size(max = 50) String keyword,
                              @Positive Integer postId, @Positive Integer actionType) {
    public ModerationQuery {
        if (page == null) page = 1;
        if (keyword != null) keyword = keyword.isBlank() ? null : keyword.strip();
    }
}
