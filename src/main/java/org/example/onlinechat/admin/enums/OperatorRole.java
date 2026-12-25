package org.example.onlinechat.admin.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum OperatorRole {

    BAR_OWNER(1),
    ADMIN(2);

    private final Integer code;
}
