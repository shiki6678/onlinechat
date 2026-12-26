package org.example.onlinechat.admin.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.pojo.dto.UpdateBarDto;
import org.example.onlinechat.admin.service.BarModerationService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class BarModerationController {
    private final BarModerationService service;

    @PatchMapping(value = "/manage/bar/{id}", consumes = "application/json")
    public Result updateProfile(@PathVariable Integer id, @Valid @RequestBody UpdateBarDto dto,
                                @AuthenticationPrincipal LoginUser viewer) {
        service.updateProfile(id, dto, null, viewer);
        return Result.success();
    }

    @PatchMapping(value = "/manage/bar/{id}", consumes = "multipart/form-data")
    public Result updateProfileWithAvatar(@PathVariable Integer id, @Valid @RequestPart("profile") UpdateBarDto dto,
                                          @RequestPart(value = "avatar", required = false) MultipartFile avatar,
                                          @AuthenticationPrincipal LoginUser viewer) {
        service.updateProfile(id, dto, avatar, viewer);
        return Result.success();
    }

    @PatchMapping("/admin/bar/{id}/status")
    public Result updateStatus(@PathVariable Integer id, @Valid @RequestBody ModerationStatusDto dto,
                               @AuthenticationPrincipal LoginUser viewer) {
        service.updateStatus(id, dto, viewer);
        return Result.success();
    }
}
