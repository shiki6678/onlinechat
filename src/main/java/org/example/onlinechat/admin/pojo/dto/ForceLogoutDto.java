package org.example.onlinechat.admin.pojo.dto;

import jakarta.validation.constraints.Size;

public record ForceLogoutDto(@Size(max = 500) String reason) {}
