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
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;
import static org.example.onlinechat.admin.service.ModerationChange.*;

@Service
@RequiredArgsConstructor
public class BarModerationService {
    private final BarMapper bars;
    private final ModerationPermissionService permissions;
    private final ModerationLogService logs;

    @Transactional
    public void updateStatus(Integer id, ModerationStatusDto dto, LoginUser actor) {
        validate(id, dto);
        var role = permissions.checkAdmin(actor);
        Bar bar = bars.selectOne(new LambdaQueryWrapper<Bar>().eq(Bar::getBarId, id).last("FOR UPDATE"));
        if (bar == null) throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        if (dto.status().equals(bar.getStatus())) return;

        requireUpdate(bars.update(null, new LambdaUpdateWrapper<Bar>()
                .eq(Bar::getBarId, id).eq(Bar::getStatus, bar.getStatus())
                .set(Bar::getStatus, dto.status())));
        var change = new ModerationChange(actor, role, id);
        logs.recordLog(change.statusLog(id, bar.getStatus(), dto, dto.blocking() ? BLOCK_BAR : RESTORE_BAR));
    }
}
