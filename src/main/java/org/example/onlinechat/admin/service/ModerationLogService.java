package org.example.onlinechat.admin.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.admin.enums.ModerationActionType;
import org.example.onlinechat.admin.enums.ModerationTargetType;
import org.example.onlinechat.admin.enums.OperatorRole;
import org.example.onlinechat.admin.mapper.ModerationLogMapper;
import org.example.onlinechat.admin.pojo.dto.ModerationLogDto;
import org.example.onlinechat.admin.pojo.entity.ModerationLog;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class ModerationLogService {

    private final ModerationLogMapper moderationLogMapper;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordLog(ModerationLogDto dto) {
        validate(dto);
        ModerationLog moderationLog = buildLog(dto);
        int rows = moderationLogMapper.insert(moderationLog);
        if (rows != 1) {
            throw new BusinessException(ErrorCode.CREATE_FAILED);
        }
    }


    private void validate(ModerationLogDto dto) {
        if (dto == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }

        if (dto.getOperatorId() == null || dto.getOperatorId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        if (dto.getOperatorRole() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        if (dto.getActionType() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        if (dto.getTargetId() == null || dto.getTargetId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        if (dto.getReason() != null
                && dto.getReason()
                      .length() > 500) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        if (dto.getActionType()
               .getTargetType() == ModerationTargetType.BAR
                && !dto.getTargetId()
                       .equals(dto.getBarId())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        ModerationActionType action = dto.getActionType();

        if (action == ModerationActionType.BAN_USER
                || action == ModerationActionType.UNBAN_USER
                || action == ModerationActionType.FORCE_LOGOUT) {
            if (dto.getBarId() != null || dto.getOperatorRole() != OperatorRole.ADMIN) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED);
            }
        } else {
            if (dto.getBarId() == null || dto.getBarId() <= 0) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED);
            }
        }
    }

    private String toJson(Object value) {
        if (value == null)
            return null;
        return objectMapper.writeValueAsString(value);
    }

    private ModerationLog buildLog(ModerationLogDto dto) {
        ModerationActionType action = dto.getActionType();
        return ModerationLog.builder()
                            .operatorId(dto.getOperatorId())
                            .operatorRole(dto.getOperatorRole()
                                             .getCode())
                            .targetType(action.getTargetType()
                                              .getCode())
                            .targetId(dto.getTargetId())
                            .barId(dto.getBarId())
                            .actionType(action.getCode())
                            .beforeValue(toJson(dto.getBeforeValue()))
                            .afterValue(toJson(dto.getAfterValue()))
                            .reason(dto.getReason())
                            .build();
    }

}
