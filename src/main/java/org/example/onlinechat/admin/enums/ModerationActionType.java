package org.example.onlinechat.admin.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ModerationActionType {

    BAN_USER(1, ModerationTargetType.USER),
    UNBAN_USER(2, ModerationTargetType.USER),
    ADD_BAR_BLACKLIST(3, ModerationTargetType.USER),
    REMOVE_BAR_BLACKLIST(4, ModerationTargetType.USER),
    FORCE_LOGOUT(5, ModerationTargetType.USER),

    UPDATE_BAR(11, ModerationTargetType.BAR),
    BLOCK_BAR(12, ModerationTargetType.BAR),
    RESTORE_BAR(13, ModerationTargetType.BAR),

    BLOCK_POST(23, ModerationTargetType.POST),
    RESTORE_POST(24, ModerationTargetType.POST),

    BLOCK_COMMENT(31, ModerationTargetType.COMMENT),
    RESTORE_COMMENT(32, ModerationTargetType.COMMENT);

    private final Integer code;
    private final ModerationTargetType targetType;

}
