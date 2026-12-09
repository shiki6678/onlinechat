package org.example.onlinechat.post.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.service.UserPostService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class UserPostController {
    private final UserPostService userPostService;

    @GetMapping("/{userId}/posts")
    public Result getUserPosts(@PathVariable Integer userId,
                               @RequestParam(defaultValue = "1") Integer page,
                               @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(userPostService.getUserPosts(userId, page, loginUser));
    }
}
