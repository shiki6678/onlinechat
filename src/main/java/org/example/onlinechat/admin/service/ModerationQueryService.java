package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.enums.ModerationActionType;
import org.example.onlinechat.admin.mapper.ModerationQueryMapper;
import org.example.onlinechat.admin.pojo.dto.ModerationQuery;
import org.example.onlinechat.admin.pojo.vo.ModerationViews.*;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;

@Service
@RequiredArgsConstructor
@Transactional
public class ModerationQueryService {
    private final ModerationPermissionService permissions;
    private final ModerationQueryMapper queries;

    // 省略吧 ID 即全局查询，只有管理员可以使用。吧主必须指定自己管理的正常吧。
    private void authorize(LoginUser viewer, ModerationQuery query) {
        if (query.barId() == null) {
            permissions.checkAdmin(viewer);
        } else {
            permissions.checkBarManagePermission(viewer, query.barId());
        }
    }

    public IPage<BarRow> bars(LoginUser viewer, ModerationQuery query) {
        permissions.checkAdmin(viewer);
        return queries.bars(new Page<>(query.page(), 20), query);
    }

    public IPage<PostRow> posts(LoginUser viewer, ModerationQuery query) {
        authorize(viewer, query);
        // 作者隐藏的帖子只保留管理所需元数据，不能通过管理列表读取其标题或正文。
        return queries.posts(new Page<>(query.page(), 20), query).convert(row ->
                row.status() == 1 ? row : new PostRow(row.postId(), row.barId(), row.barName(),
                        row.authorId(), row.authorName(), null, null, row.status(),
                        row.moderationStatus(), row.createTime()));
    }

    public IPage<CommentRow> comments(LoginUser viewer, ModerationQuery query) {
        authorize(viewer, query);
        return queries.comments(new Page<>(query.page(), 20), query).convert(row ->
                row.postStatus() == 1 ? row : new CommentRow(row.commentId(), row.postId(), row.barId(),
                        row.barName(), row.rootId(), row.parentId(), row.authorId(), row.authorName(),
                        null, row.postStatus(), row.moderationStatus(), row.createTime()));
    }

    public IPage<LogRow> logs(LoginUser viewer, ModerationQuery query) {
        authorize(viewer, query);
        if (query.actionType() != null && Arrays.stream(ModerationActionType.values())
                .noneMatch(action -> action.getCode().equals(query.actionType()))) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        return queries.logs(new Page<>(query.page(), 20), query);
    }
}
