package org.example.onlinechat.admin.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.service.PostModerationService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PostModerationController {
    private final PostModerationService service;

    @PatchMapping("/manage/post/{id}/status")
    public Result updateStatus(@PathVariable Integer id, @Valid @RequestBody ModerationStatusDto dto,
                               @AuthenticationPrincipal LoginUser viewer) {
        service.updateStatus(id, dto, viewer);
        return Result.success();
    }
}
