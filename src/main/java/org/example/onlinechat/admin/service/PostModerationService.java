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
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;
import static org.example.onlinechat.admin.service.ModerationChange.*;

@Service
@RequiredArgsConstructor
public class PostModerationService {
    private final PostMapper posts;
    private final ModerationPermissionService permissions;
    private final ModerationLogService logs;

    record ManagedPost(Post post, ModerationChange change) {}

    // 先定位所属吧，再按吧、帖子顺序加锁。评论管理也通过这里确定操作范围。
    ManagedPost lockPost(Integer id, LoginUser actor) {
        var target = posts.selectOne(new LambdaQueryWrapper<Post>()
                .select(Post::getBarId).eq(Post::getPostId, id));
        if (target == null) throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        var scope = permissions.lockBar(actor, target.getBarId(), false);
        Post post = posts.selectOne(new LambdaQueryWrapper<Post>()
                .select(Post::getPostId, Post::getBarId, Post::getModerationStatus)
                .eq(Post::getPostId, id).eq(Post::getBarId, target.getBarId()).last("FOR UPDATE"));
        if (post == null) throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        return new ManagedPost(post, scope.change());
    }

    @Transactional
    public void updateStatus(Integer id, ModerationStatusDto dto, LoginUser actor) {
        validate(id, dto);
        var scope = lockPost(id, actor);
        Integer previous = scope.post().getModerationStatus();
        if (dto.status().equals(previous)) return;

        requireUpdate(posts.update(null, new LambdaUpdateWrapper<Post>()
                .eq(Post::getPostId, id).eq(Post::getBarId, scope.change().barId())
                .eq(Post::getModerationStatus, previous)
                .set(Post::getModerationStatus, dto.status())));
        logs.recordLog(scope.change().statusLog(id, previous, dto, dto.blocking() ? BLOCK_POST : RESTORE_POST));
    }
}
