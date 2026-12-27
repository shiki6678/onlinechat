package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.pojo.vo.UserOperationVo;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;

@Service
@RequiredArgsConstructor
public class UserModerationService {
    private final ModerationPermissionService permissions;
    private final UserMapper users;
    private final ModerationLogService logs;
    private final UserSessionService sessions;

    @Transactional
    public UserOperationVo updateStatus(Integer id, ModerationStatusDto dto, LoginUser actor) {
        ModerationChange.validate(id, dto);
        var change = new ModerationChange(actor, permissions.checkAdmin(actor), null);
        int previous = lockTarget(id, actor);
        boolean changed = previous != dto.status();
        if (!changed && !dto.blocking()) return new UserOperationVo(previous, 0);

        var ids = sessions.snapshot(id);
        if (!dto.blocking() && !ids.isEmpty()) {
            throw new BusinessException(ErrorCode.SESSION_CLEANUP_REQUIRED);
        }
        if (changed) {
            ModerationChange.requireUpdate(users.update(null, new LambdaUpdateWrapper<User>()
                    .eq(User::getUserId, id).eq(User::getRole, 0).eq(User::getStatus, previous)
                    .set(User::getStatus, dto.status())));
            logs.recordLog(change.statusLog(id, previous, dto, dto.blocking() ? BAN_USER : UNBAN_USER));
        }
        // 重复封禁可重试上一次失败的会话清理，不重复记录状态变更。
        return sessions.revokeAfterCommit(id, dto.status(), ids);
    }

    @Transactional
    public UserOperationVo forceLogout(Integer id, String reason, LoginUser actor) {
        ModerationChange.validateId(id);
        if (reason != null && reason.length() > 500) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        var change = new ModerationChange(actor, permissions.checkAdmin(actor), null);
        int status = lockTarget(id, actor);
        if (status != 1) throw new BusinessException(ErrorCode.USER_STATE_CONFLICT);
        var ids = sessions.snapshot(id);
        if (!ids.isEmpty()) {
            logs.recordLog(change.log(id, FORCE_LOGOUT, Map.of("sessionCount", ids.size()),
                    Map.of("requestedRevocations", ids.size()), reason));
        }
        return sessions.revokeAfterCommit(id, status, ids);
    }

    private int lockTarget(Integer id, LoginUser actor) {
        if (id.equals(actor.userId())) throw new BusinessException(ErrorCode.NO_PERMISSION);
        User target = users.selectOne(new LambdaQueryWrapper<User>()
                .select(User::getRole, User::getStatus).eq(User::getUserId, id).last("FOR UPDATE"));
        if (target == null) throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        if (!Integer.valueOf(0).equals(target.getRole())) throw new BusinessException(ErrorCode.NO_PERMISSION);
        if (!Integer.valueOf(0).equals(target.getStatus()) && !Integer.valueOf(1).equals(target.getStatus())) {
            throw new BusinessException(ErrorCode.USER_STATE_CONFLICT);
        }
        return target.getStatus();
    }
}
