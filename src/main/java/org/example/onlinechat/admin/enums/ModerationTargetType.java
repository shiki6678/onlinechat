package org.example.onlinechat.admin.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ModerationTargetType {

    USER(1),
    BAR(2),
    POST(3),
    COMMENT(4);

    private final Integer code;
}