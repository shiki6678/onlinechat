-- 在原有 moderation_log 上执行一次，保留原有吧级操作范围。
ALTER TABLE moderation_log
    DROP CHECK chk_log_target_action,
    DROP CHECK chk_log_scope,
    MODIFY COLUMN action_type TINYINT UNSIGNED NOT NULL COMMENT '1全局封禁，2全局解封，3加入吧黑名单，4移出吧黑名单，5强制下线，11修改吧资料，12屏蔽吧，13恢复吧，23屏蔽帖子，24恢复帖子，31屏蔽评论，32恢复评论',
    ADD CONSTRAINT chk_log_target_action_v2 CHECK (
        (target_type = 1 AND action_type IN (1, 2, 3, 4, 5)) OR
        (target_type = 2 AND action_type IN (11, 12, 13)) OR
        (target_type = 3 AND action_type IN (23, 24)) OR
        (target_type = 4 AND action_type IN (31, 32))
    ),
    ADD CONSTRAINT chk_log_scope_v2 CHECK (
        (action_type IN (1, 2, 5) AND bar_id IS NULL) OR
        (action_type NOT IN (1, 2, 5) AND bar_id IS NOT NULL)
    );
