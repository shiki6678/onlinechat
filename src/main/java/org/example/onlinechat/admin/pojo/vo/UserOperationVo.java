package org.example.onlinechat.admin.pojo.vo;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public class UserOperationVo {
    private final int status;
    private final int sessionCount;
    private int revokedCount;

    public void recordRevocation() {
        revokedCount++;
    }

    public boolean isCleanupComplete() {
        return revokedCount == sessionCount;
    }
}
