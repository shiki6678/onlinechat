package org.example.onlinechat.admin.pojo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record UserModerationQuery(@Positive Integer page, @Positive Integer userId,
                                  @Min(0) @Max(1) Integer status, @Min(0) @Max(1) Integer role,
                                  @Size(max = 50) String keyword) {
    public UserModerationQuery {
        if (page == null) page = 1;
        if (keyword != null) keyword = keyword.isBlank() ? null : keyword.strip();
    }
}
