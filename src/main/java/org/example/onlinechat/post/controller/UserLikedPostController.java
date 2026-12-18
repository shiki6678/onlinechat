package org.example.onlinechat.post.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.service.UserLikedPostService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class UserLikedPostController {
    private final UserLikedPostService service;
    @GetMapping("/likes")
    public Result likes(@RequestParam(defaultValue = "1") Integer page,
                        @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(service.getLikes(page, viewer));
    }
}
