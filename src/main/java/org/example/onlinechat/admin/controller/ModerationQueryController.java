package org.example.onlinechat.admin.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ModerationQuery;
import org.example.onlinechat.admin.pojo.dto.UserModerationQuery;
import org.example.onlinechat.admin.service.ModerationQueryService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ModerationQueryController {
    private final ModerationQueryService service;

    @GetMapping("/admin/users")
    public Result users(@Valid @ModelAttribute UserModerationQuery query, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.users(viewer, query));
    }

    @GetMapping("/admin/bars")
    public Result bars(@Valid @ModelAttribute ModerationQuery query, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.bars(viewer, query));
    }

    @GetMapping("/manage/posts")
    public Result posts(@Valid @ModelAttribute ModerationQuery query, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.posts(viewer, query));
    }

    @GetMapping("/manage/comments")
    public Result comments(@Valid @ModelAttribute ModerationQuery query, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.comments(viewer, query));
    }

    @GetMapping("/manage/logs")
    public Result logs(@Valid @ModelAttribute ModerationQuery query, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.logs(viewer, query));
    }
}
