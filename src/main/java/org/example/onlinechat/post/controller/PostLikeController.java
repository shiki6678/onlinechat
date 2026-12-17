package org.example.onlinechat.post.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.service.PostLikeService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/post/{postId}")
public class PostLikeController {
    private final PostLikeService postLikeService;
    @PutMapping("/like")
    public Result postLike(@AuthenticationPrincipal LoginUser loginUser,
                           @PathVariable Integer postId,
                           @RequestParam Integer status){
        postLikeService.postLike(loginUser,postId,status);
        return Result.success();
    }
}
