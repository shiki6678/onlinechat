package org.example.onlinechat.post.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.service.BarPostService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/bar")
public class BarPostController {
    private final BarPostService barPostService;
    @GetMapping("/{barId}/posts")
    public Result getBarPosts(@PathVariable Integer barId,
                              @RequestParam(defaultValue = "1") Integer page, @AuthenticationPrincipal LoginUser loginUser){
        return Result.success(barPostService.getBarPosts(barId,page,loginUser));
    }
}
