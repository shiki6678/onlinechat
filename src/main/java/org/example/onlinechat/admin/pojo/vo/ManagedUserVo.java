package org.example.onlinechat.admin.pojo.vo;

import java.time.LocalDateTime;

public record ManagedUserVo(Integer userId, String username, String avatar, String maskedEmail,
                            Integer status, Integer role, LocalDateTime createTime, LocalDateTime lastLogin,
                            boolean canBan, boolean canUnban, boolean canForceLogout) {}
