package org.example.onlinechat.admin.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.onlinechat.admin.pojo.vo.UserOperationVo;
import org.example.onlinechat.common.LoginUser;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
class UserSessionService {
    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    // 持有目标用户行锁时取快照，提交后不再按用户名重新查询，以免误删新登录。
    List<String> snapshot(Integer userId) {
        return sessions.findByPrincipalName(userId.toString()).values().stream()
                .filter(session -> belongsTo(session, userId))
                .map(Session::getId).toList();
    }

    private boolean belongsTo(Session session, Integer userId) {
        SecurityContext context = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        return context != null && context.getAuthentication() != null
                && context.getAuthentication().getPrincipal() instanceof LoginUser user
                && userId.equals(user.userId());
    }

    UserOperationVo revokeAfterCommit(Integer userId, int status, List<String> ids) {
        var result = new UserOperationVo(status, ids.size());
        if (ids.isEmpty()) return result;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (String id : ids) {
                    if (revoke(id)) result.recordRevocation();
                }
                if (!result.isCleanupComplete()) {
                    log.error("用户 {} 会话未完全清理，剩余 {} 个，请重试", userId, ids.size() - result.getRevokedCount());
                }
            }
        });
        return result;
    }

    private boolean revoke(String id) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                sessions.deleteById(id);
                return true;
            } catch (RuntimeException failure) {
                // 异常消息可能包含会话键，只记录类型，继续处理其他设备。
                log.warn("清理会话失败，异常类型 {}", failure.getClass().getSimpleName());
            }
        }
        return false;
    }
}
