package org.example.onlinechat.admin.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ForceLogoutDto;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.service.UserModerationService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/user/{userId}")
@RequiredArgsConstructor
public class UserModerationController {
    private final UserModerationService service;

    @PatchMapping("/status")
    public Result status(@PathVariable Integer userId, @Valid @RequestBody ModerationStatusDto dto,
                         @AuthenticationPrincipal LoginUser actor) {
        return Result.success(service.updateStatus(userId, dto, actor));
    }

    @PostMapping("/force-logout")
    public Result forceLogout(@PathVariable Integer userId, @Valid @RequestBody(required = false) ForceLogoutDto dto,
                              @AuthenticationPrincipal LoginUser actor) {
        return Result.success(service.forceLogout(userId, dto == null ? null : dto.reason(), actor));
    }
}
