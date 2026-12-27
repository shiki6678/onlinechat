package org.example.onlinechat.admin.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ModerationQuery;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.service.BarBlacklistService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class BarBlacklistController {
    private final BarBlacklistService service;

    @GetMapping("/manage/blacklist")
    public Result list(@Valid @ModelAttribute ModerationQuery query, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.list(viewer, query));
    }

    @PatchMapping("/manage/bar/{barId}/blacklist/{userId}")
    public Result update(@PathVariable int barId, @PathVariable int userId,
                         @Valid @RequestBody ModerationStatusDto dto, @AuthenticationPrincipal LoginUser actor) {
        service.update(barId, userId, dto, actor);
        return Result.success();
    }
}
