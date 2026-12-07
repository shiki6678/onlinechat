package org.example.onlinechat.post.controller;


import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.pojo.dto.CreatePostDto;
import org.example.onlinechat.post.service.PostService;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/post")
public class PostController {
    private final PostService postService;

    @PostMapping("/create")
    public Result createPost(@Valid @RequestBody CreatePostDto createPostDto,
                             @RequestAttribute("userid") Integer userid) {
        return Result.success(postService.createPost(createPostDto, userid));
    }
    @GetMapping("/{postId}")
    public Result getPostDetail(@PathVariable("postId")Integer postId){
        return Result.success(postService.getPostDetail(postId));
    }


}
