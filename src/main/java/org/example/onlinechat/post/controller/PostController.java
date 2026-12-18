package org.example.onlinechat.post.controller;


import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.pojo.dto.CreatePostDto;
import org.example.onlinechat.post.pojo.dto.EditPostDto;
import org.example.onlinechat.post.service.PostService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/post")
public class PostController {
    private final PostService postService;

    @PostMapping("/create")
    public Result createPost(@Valid @RequestBody CreatePostDto createPostDto,
                             @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(postService.createPost(createPostDto, loginUser.userId()));
    }
    @GetMapping("/{postId}")
    public Result getPostDetail(@PathVariable("postId")Integer postId,
                                @AuthenticationPrincipal LoginUser loginUser){
        return Result.success(postService.getPostDetail(postId,loginUser));
    }

    @PatchMapping("/{postId}")
    public Result hidePost(@PathVariable("postId")Integer postId,
                             @AuthenticationPrincipal LoginUser loginUser){
        postService.hidePost(postId,loginUser);
        return Result.success();
    }

    @DeleteMapping("/{postId}")
    public Result deletePost(@PathVariable Integer postId,
                             @AuthenticationPrincipal LoginUser loginUser) {
        postService.deletePost(postId, loginUser);
        return Result.success();
    }

    @PatchMapping("/{postId}/restore")
    public Result restorePost(@PathVariable Integer postId,
                              @AuthenticationPrincipal LoginUser loginUser) {
        postService.restorePost(postId, loginUser);
        return Result.success();
    }

    @PatchMapping("/{postId}/content")
    public Result editPost(@PathVariable Integer postId,
                           @Valid @RequestBody EditPostDto dto,
                           @AuthenticationPrincipal LoginUser loginUser) {
        postService.editPost(postId, dto, loginUser);
        return Result.success();
    }
}
