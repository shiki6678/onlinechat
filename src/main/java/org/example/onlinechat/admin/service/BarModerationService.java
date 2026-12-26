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
import org.example.onlinechat.admin.pojo.dto.UpdateBarDto;
import org.example.onlinechat.config.AliOSSUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.Objects;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;
import static org.example.onlinechat.admin.service.ModerationChange.*;

@Service
@RequiredArgsConstructor
public class BarModerationService {
    private final BarMapper bars;
    private final ModerationPermissionService permissions;
    private final ModerationLogService logs;
    private final AliOSSUtils oss;
    private final TransactionTemplate transactions;

    public void updateProfile(Integer id, UpdateBarDto dto, MultipartFile avatar, LoginUser actor) {
        validateId(id);
        // 网络上传放在事务外，上传前先鉴权，入库时再根据加锁后的数据复查。
        if (avatar != null) permissions.checkBarManagePermission(actor, id);
        String url = avatar == null ? null : oss.uploadAvatar(avatar);
        transactions.executeWithoutResult(tx -> saveProfile(id, dto, url, actor));
    }

    private void saveProfile(int id, UpdateBarDto dto, String url, LoginUser actor) {
        var scope = permissions.lockBar(actor, id, true);
        Bar old = scope.bar();
        var before = new LinkedHashMap<String, String>();
        var after = new LinkedHashMap<String, String>();
        var update = new LambdaUpdateWrapper<Bar>().eq(Bar::getBarId, id);
        if (!Objects.equals(old.getBarName(), dto.getBarName())) {
            if (bars.exists(new LambdaQueryWrapper<Bar>().eq(Bar::getBarName, dto.getBarName())
                    .ne(Bar::getBarId, id))) throw new BusinessException(ErrorCode.BAR_NAME_ALREADY_EXISTS);
            update.set(Bar::getBarName, dto.getBarName());
            before.put("barName", old.getBarName());
            after.put("barName", dto.getBarName());
        }
        if (dto.getBarBio() != null && !Objects.equals(old.getBarBio(), dto.getBarBio())) {
            update.set(Bar::getBarBio, dto.getBarBio());
            before.put("barBio", old.getBarBio());
            after.put("barBio", dto.getBarBio());
        }
        if (url != null && !url.equals(old.getBarAvatar())) {
            update.set(Bar::getBarAvatar, url);
            before.put("barAvatar", old.getBarAvatar());
            after.put("barAvatar", url);
        }
        if (after.isEmpty()) return;
        requireUpdate(bars.update(null, update));
        logs.recordLog(scope.change().log(id, UPDATE_BAR, before, after, dto.getReason()));
    }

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
