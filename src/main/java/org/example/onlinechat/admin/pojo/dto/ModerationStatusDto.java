package org.example.onlinechat.admin.pojo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ModerationStatusDto(
        @NotNull @Min(0) @Max(1) Integer status,
        @Size(max = 500) String reason) {
    public boolean blocking() {
        return Integer.valueOf(0).equals(status);
    }
}
