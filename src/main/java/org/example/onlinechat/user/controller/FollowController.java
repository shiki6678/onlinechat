package org.example.onlinechat.user.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.user.service.FollowService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class FollowController {
    private final FollowService service;
    @PutMapping("/{targetId}/follow")
    public Result follow(@PathVariable Integer targetId, @RequestParam Integer status,
                         @AuthenticationPrincipal LoginUser viewer) {
        service.setFollow(targetId, status, viewer);
        return Result.success();
    }
    @GetMapping("/{targetId}/follow")
    public Result state(@PathVariable Integer targetId, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.state(targetId, viewer));
    }
    @GetMapping("/friends")
    public Result friends(@RequestParam(defaultValue = "1") Integer page, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.friends(page, viewer));
    }
    @GetMapping("/following")
    public Result following(@RequestParam(defaultValue = "1") Integer page, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.following(page, viewer));
    }
    @GetMapping("/followers")
    public Result followers(@RequestParam(defaultValue = "1") Integer page, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.followers(page, viewer));
    }
}
