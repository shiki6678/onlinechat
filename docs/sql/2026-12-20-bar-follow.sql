CREATE TABLE IF NOT EXISTS bar_follow (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id INT UNSIGNED NOT NULL,
    bar_id BIGINT UNSIGNED NOT NULL,
    status TINYINT NOT NULL COMMENT '1 关注，0 取消，保留版本防止旧请求覆盖',
    version BIGINT NOT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_bar (user_id, bar_id),
    KEY idx_following (user_id, status, update_time, id),
    KEY idx_followers (bar_id, status),
    CONSTRAINT chk_bar_follow_status CHECK (status IN (0, 1)),
    CONSTRAINT chk_bar_follow_version CHECK (version > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='吧关注关系';

-- 仅回填缺失的吧主关系，重复执行保留版本与关注时间。
INSERT INTO bar_follow (user_id, bar_id, status, version, create_time, update_time)
SELECT b.create_id, b.bar_id, 1, 1, b.create_time, b.create_time
FROM bar b
LEFT JOIN bar_follow f ON f.user_id = b.create_id AND f.bar_id = b.bar_id
WHERE f.id IS NULL;
