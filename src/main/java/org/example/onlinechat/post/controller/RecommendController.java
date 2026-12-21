package org.example.onlinechat.post.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.service.RecommendService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class RecommendController {
    private final RecommendService recommendService;

    @GetMapping("/")
    public Result getRecommend(@RequestParam(defaultValue = "1") Integer page,
                               @RequestParam(defaultValue = "hot") String sort,
                               @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(recommendService.getRecommend(page, sort, loginUser));
    }

}
