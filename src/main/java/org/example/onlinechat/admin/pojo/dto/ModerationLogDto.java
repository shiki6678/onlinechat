package org.example.onlinechat.admin.pojo.dto;

import lombok.Builder;
import lombok.Getter;
import org.example.onlinechat.admin.enums.ModerationActionType;
import org.example.onlinechat.admin.enums.OperatorRole;

/** 管理业务内部使用，操作身份由权限校验服务确定。 */
@Getter
@Builder
public class ModerationLogDto {
    private final Integer operatorId;
    private final OperatorRole operatorRole;
    private final ModerationActionType actionType;
    private final Long targetId;
    /** 全局封禁、解封用户时为空。 */
    private final Long barId;
    /** 由日志服务统一序列化为 JSON。 */
    private final Object beforeValue;
    private final Object afterValue;
    private final String reason;
}
