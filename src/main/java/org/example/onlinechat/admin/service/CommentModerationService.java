package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.example.onlinechat.post.mapper.CommentMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Comment;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;
import static org.example.onlinechat.admin.service.ModerationChange.*;

@Service
@RequiredArgsConstructor
public class CommentModerationService {
    private final CommentMapper comments;
    private final PostMapper posts;
    private final PostModerationService postManagement;
    private final ModerationLogService logs;

    @Transactional
    public void updateStatus(Integer id, ModerationStatusDto dto, LoginUser actor) {
        validate(id, dto);
        var target = comments.selectOne(new LambdaQueryWrapper<Comment>()
                .select(Comment::getPostId).eq(Comment::getCommentId, id));
        if (target == null) throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        var scope = postManagement.lockPost(target.getPostId(), actor);
        Comment comment = comments.selectForUpdate(id);
        if (comment == null || !target.getPostId().equals(comment.getPostId())
                || !Integer.valueOf(1).equals(comment.getStatus())) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND);
        }
        int previous = comment.getModerationStatus();
        if (previous == dto.status()) return;

        requireUpdate(comments.update(null, new LambdaUpdateWrapper<Comment>()
                .eq(Comment::getCommentId, id).eq(Comment::getPostId, comment.getPostId())
                .eq(Comment::getStatus, 1).eq(Comment::getModerationStatus, previous)
                .set(Comment::getModerationStatus, dto.status())));
        int delta = dto.status() - previous;
        requireUpdate(posts.adjustModeratedCommentCount(comment.getPostId(), delta));
        if (comment.getRootId() != null) {
            requireUpdate(dto.blocking()
                    ? comments.decrementReplyCount(comment.getRootId(), comment.getPostId())
                    : comments.restoreReplyCount(comment.getRootId(), comment.getPostId()));
        }
        logs.recordLog(scope.change().statusLog(id, previous, dto,
                dto.blocking() ? BLOCK_COMMENT : RESTORE_COMMENT));
    }
}
