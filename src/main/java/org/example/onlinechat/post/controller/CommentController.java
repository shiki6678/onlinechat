package org.example.onlinechat.post.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.post.pojo.dto.CreateCommentDto;
import org.example.onlinechat.post.service.CommentService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RequiredArgsConstructor
@RestController
@RequestMapping("/post/{postId}/comment")
public class CommentController {
    private final CommentService commentService;
    @PostMapping("/create")
    public Result createComment(@AuthenticationPrincipal LoginUser loginUser,
                                @PathVariable Integer postId,
                                @Valid@RequestBody CreateCommentDto createCommentDto){
        return Result.success(commentService.createComment(loginUser,postId,createCommentDto));
    }
    @GetMapping()
    public Result getPostComments(@RequestParam(defaultValue = "1") Integer page,
                                 @PathVariable Integer postId,
                                 @AuthenticationPrincipal LoginUser loginUser){
        return Result.success(commentService.getPostComments(page,postId,loginUser));
    }
    @GetMapping("/{rootId}/replies")
    public Result getReplies(@RequestParam(defaultValue = "1") Integer page,
                             @PathVariable Integer postId,
                             @PathVariable Integer rootId,
                             @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(commentService.getReplies(page, postId, rootId, loginUser));
    }

    @DeleteMapping("/{commentId}")
    public Result deleteComment(@AuthenticationPrincipal LoginUser loginUser,
                                @PathVariable Integer postId,
                                @PathVariable Integer commentId){
        commentService.deleteComment(loginUser,postId,commentId);
        return Result.success();
    }
}
