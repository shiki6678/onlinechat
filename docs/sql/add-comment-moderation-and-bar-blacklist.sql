-- 第五阶段一次性迁移。已手工完成本阶段的库不要重复执行。
-- 前置检查：user.status 仅有 0/1，post.status 和 comment.status 仅有 1/2。
-- 若有旧屏蔽记录（status = 0），先单独迁移并启用管理状态过滤，避免误公开。
-- 兼容已预先添加 INT 类型 role 和 bar.status 的旧库，保留已有值。
SET @role_op = IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'user' AND column_name = 'role'
), 'MODIFY', 'ADD');
SET @ddl = CONCAT('ALTER TABLE `user` ', @role_op,
    ' COLUMN `role` TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT ''0普通用户，1平台管理员''');
PREPARE change_column FROM @ddl;
EXECUTE change_column;
DEALLOCATE PREPARE change_column;

-- 不指定任何环境的管理员账号，部署时由维护者单独设置。
ALTER TABLE `user`
    ADD CONSTRAINT chk_user_status CHECK (status IN (0, 1));

SET @bar_status_op = IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'bar' AND column_name = 'status'
), 'MODIFY', 'ADD');
SET @ddl = CONCAT('ALTER TABLE `bar` ', @bar_status_op,
    ' COLUMN status TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT ''0平台屏蔽，1正常''');
PREPARE change_column FROM @ddl;
EXECUTE change_column;
DEALLOCATE PREPARE change_column;

ALTER TABLE `bar`
    ADD COLUMN update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最后修改时间',
    ADD CONSTRAINT chk_bar_status CHECK (status IN (0, 1));

ALTER TABLE `post`
    MODIFY COLUMN status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1正常，2隐藏',
    ADD COLUMN moderation_status TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1正常，0屏蔽';

ALTER TABLE `comment`
    MODIFY COLUMN status TINYINT NOT NULL DEFAULT 1 COMMENT '1正常，2作者已删除（保留楼层占位）',
    ADD COLUMN moderation_status TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1正常，0屏蔽',
    ADD CONSTRAINT chk_comment_status CHECK (status IN (1, 2)),
    ADD CONSTRAINT chk_comment_moderation_status CHECK (moderation_status IN (0, 1)),
    COMMENT = '帖子评论及回复表';

-- MySQL 保存吧内访问限制，Redis 缓存 status = 0 的用户。无记录表示未受限。
CREATE TABLE bar_blacklist (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    bar_id BIGINT UNSIGNED NOT NULL COMMENT '所属吧ID',
    user_id INT UNSIGNED NOT NULL COMMENT '被管理用户ID',
    status TINYINT UNSIGNED NOT NULL COMMENT '0禁止访问本吧，1已解除限制',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次加入时间',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后变更时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_bar_user (bar_id, user_id),
    KEY idx_blacklist_bar_status_time (bar_id, status, update_time, id),
    KEY idx_blacklist_user_status_bar (user_id, status, bar_id),
    CONSTRAINT chk_bar_blacklist_status CHECK (status IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='吧内用户访问限制';

-- 保留操作发生时的身份和状态。目标删除后仍保留日志。
CREATE TABLE moderation_log (
    log_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    operator_id INT UNSIGNED NOT NULL COMMENT '操作人用户ID',
    operator_role TINYINT UNSIGNED NOT NULL COMMENT '操作身份：1吧主，2平台管理员',
    target_type TINYINT UNSIGNED NOT NULL COMMENT '1用户，2吧，3帖子，4评论及回复',
    target_id BIGINT UNSIGNED NOT NULL COMMENT '操作对象ID',
    bar_id BIGINT UNSIGNED DEFAULT NULL COMMENT '所属吧ID，全局用户操作为空',
    action_type TINYINT UNSIGNED NOT NULL COMMENT '1全局封禁，2全局解封，3加入吧黑名单，4移出吧黑名单，11修改吧资料，12屏蔽吧，13恢复吧，23屏蔽帖子，24恢复帖子，31屏蔽评论，32恢复评论',
    before_value JSON DEFAULT NULL COMMENT '操作前相关字段',
    after_value JSON DEFAULT NULL COMMENT '操作后相关字段',
    reason VARCHAR(500) DEFAULT NULL COMMENT '管理原因',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
    PRIMARY KEY (log_id),
    KEY idx_log_bar_time (bar_id, create_time, log_id),
    KEY idx_log_operator_time (operator_id, create_time, log_id),
    KEY idx_log_target_time (target_type, target_id, create_time, log_id),
    KEY idx_log_time (create_time, log_id),
    CONSTRAINT chk_log_operator_role CHECK (operator_role IN (1, 2)),
    CONSTRAINT chk_log_target_action CHECK (
        (target_type = 1 AND action_type IN (1, 2, 3, 4)) OR
        (target_type = 2 AND action_type IN (11, 12, 13)) OR
        (target_type = 3 AND action_type IN (23, 24)) OR
        (target_type = 4 AND action_type IN (31, 32))
    ),
    CONSTRAINT chk_log_scope CHECK (
        (action_type IN (1, 2) AND bar_id IS NULL) OR
        (action_type NOT IN (1, 2) AND bar_id IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台管理员与吧主管理操作日志';
