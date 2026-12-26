package org.example.onlinechat.admin.service;

import org.example.onlinechat.admin.enums.ModerationActionType;
import org.example.onlinechat.admin.enums.OperatorRole;
import org.example.onlinechat.admin.pojo.dto.ModerationLogDto;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;

import java.util.Map;

/** 仅在权限校验通过后创建，日志的身份和范围均来自服务端。 */
record ModerationChange(LoginUser actor, OperatorRole role, int barId) {
    static void validateId(Integer id) {
        if (id == null || id <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }

    static void validate(Integer id, ModerationStatusDto dto) {
        validateId(id);
        if (dto == null || dto.status() == null || (dto.status() != 0 && dto.status() != 1)
                || (dto.reason() != null && dto.reason().length() > 500)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
    }

    static void requireUpdate(int rows) {
        if (rows != 1) throw new BusinessException(ErrorCode.UPDATE_FAILED);
    }

    ModerationLogDto statusLog(int targetId, int before, ModerationStatusDto dto, ModerationActionType action) {
        String field = switch (action.getTargetType()) {
            case BAR -> "status";
            case POST, COMMENT -> "moderationStatus";
            default -> throw new IllegalArgumentException("不支持的管理对象");
        };
        return log(targetId, action, Map.of(field, before), Map.of(field, dto.status()), dto.reason());
    }

    ModerationLogDto log(int targetId, ModerationActionType action, Object before, Object after, String reason) {
        return ModerationLogDto.builder().operatorId(actor.userId()).operatorRole(role)
                .targetId((long) targetId).barId((long) barId).actionType(action)
                .beforeValue(before).afterValue(after).reason(reason).build();
    }
}
