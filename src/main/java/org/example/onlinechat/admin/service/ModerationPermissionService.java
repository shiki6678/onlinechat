package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.enums.OperatorRole;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ModerationPermissionService {

    private final UserMapper userMapper;
    private final BarMapper barMapper;

    public OperatorRole checkBarManagePermission(LoginUser loginUser, Integer barId) {
        User user = getActiveOperator(loginUser);
        if (barId == null || barId <= 0) {
            throw new BusinessException(ErrorCode.REQUEST_INVALID);
        }

        return resolveRole(user, barMapper.selectById(barId));
    }

    record ManagedBar(Bar bar, ModerationChange change) {}

    // 资料修改需要写锁，帖子与评论管理只需保证所属吧在事务中不被屏蔽。
    ManagedBar lockBar(LoginUser actor, int barId, boolean editingBar) {
        User user = getActiveOperator(actor);
        Bar bar = barMapper.selectOne(new LambdaQueryWrapper<Bar>()
                .eq(Bar::getBarId, barId).last(editingBar ? "FOR UPDATE" : "FOR SHARE"));
        return new ManagedBar(bar, new ModerationChange(actor, resolveRole(user, bar), barId));
    }

    private OperatorRole resolveRole(User user, Bar bar) {
        if (bar == null) {
            throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        }
        // 管理员可以恢复已屏蔽的吧，兼任吧主时也以管理员身份操作。
        if (Integer.valueOf(1).equals(user.getRole())) {
            return OperatorRole.ADMIN;
        }
        if (!Integer.valueOf(1).equals(bar.getStatus()) || !user.getUserId().equals(bar.getCreateId())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
        return OperatorRole.BAR_OWNER;
    }

    public OperatorRole checkAdmin(LoginUser loginUser) {
        User user = getActiveOperator(loginUser);
        if (!Integer.valueOf(1).equals(user.getRole())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
        return OperatorRole.ADMIN;
    }

    private User getActiveOperator(LoginUser loginUser) {
        if (loginUser == null || loginUser.userId() == null || loginUser.userId() <= 0) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }
        Integer role = loginUser.role();
        if (role == null || (role != 0 && role != 1)) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }

        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .select(User::getUserId, User::getStatus, User::getRole)
                .eq(User::getUserId, loginUser.userId()).last("FOR SHARE"));
        if (user == null || !role.equals(user.getRole())) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.NO_PERMISSION);
        }
        return user;
    }
}
