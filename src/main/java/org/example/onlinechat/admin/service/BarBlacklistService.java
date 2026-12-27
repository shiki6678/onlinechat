package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ModerationQuery;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.bar.mapper.BarBlacklistMapper;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;

@Service
@RequiredArgsConstructor
@Transactional
public class BarBlacklistService {
    private final ModerationPermissionService permissions;
    private final BarBlacklistMapper blacklist;
    private final BarAccessService access;
    private final ModerationLogService logs;
    private final UserMapper users;

    public IPage<BarBlacklistMapper.Entry> list(LoginUser actor, ModerationQuery query) {
        if (query.barId() == null) permissions.checkAdmin(actor);
        else permissions.checkBarManagePermission(actor, query.barId());
        return blacklist.list(new Page<>(query.page(), 20), query.barId(), query.keyword());
    }

    public void update(int barId, int userId, ModerationStatusDto dto, LoginUser actor) {
        ModerationChange.validateId(barId);
        ModerationChange.validate(userId, dto);
        var scope = permissions.lockBar(actor, barId, true);
        if (dto.blocking()) {
            User target = users.selectOne(new LambdaQueryWrapper<User>()
                    .select(User::getUserId, User::getRole).eq(User::getUserId, userId).last("FOR SHARE"));
            if (target == null) throw new BusinessException(ErrorCode.USER_NOT_FOUND);
            if (actor.userId() == userId || scope.bar().getCreateId() == userId || !Integer.valueOf(0).equals(target.getRole())) {
                throw new BusinessException(ErrorCode.NO_PERMISSION);
            }
        }
        Integer previous = blacklist.currentStatus(barId, userId);
        int before = previous == null ? 1 : previous;
        if (before != dto.status()) {
            // MySQL 的 upsert 更新已有行时可返回 2。
            if (blacklist.save(barId, userId, dto.status()) < 1) throw new BusinessException(ErrorCode.UPDATE_FAILED);
            logs.recordLog(scope.change().statusLog(userId, before, dto,
                    dto.blocking() ? ADD_BAR_BLACKLIST : REMOVE_BAR_BLACKLIST));
        }
        access.refreshAfterCommit(barId, userId, dto.blocking());
    }
}
