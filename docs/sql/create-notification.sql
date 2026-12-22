CREATE TABLE `notifications` (
  -- 1. 基础字段
  `notification_id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '通知主键',
  `receiver_id` INT UNSIGNED NOT NULL COMMENT '接收通知的用户',
  `sender_id` INT UNSIGNED NOT NULL COMMENT '触发通知的用户',
  `type` TINYINT UNSIGNED NOT NULL COMMENT '通知类型',

  -- 2. 业务关联字段
  `post_id` INT UNSIGNED DEFAULT NULL COMMENT '关联帖子 ID',
  `comment_id` INT DEFAULT NULL COMMENT '触发通知的评论 ID',
  `root_id` INT DEFAULT NULL COMMENT '所属一级评论 ID',

  -- 3. 状态及时间字段
  `is_read` TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0 未读，1 已读',
  `create_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '通知创建时间',
  `read_time` DATETIME(3) DEFAULT NULL COMMENT '首次阅读时间',

  -- 4. 幂等字段
  `event_key` VARCHAR(100) NOT NULL COMMENT '唯一业务事件标识',

  -- 主键与索引
  PRIMARY KEY (`notification_id`),
  UNIQUE KEY `uk_event_key` (`event_key`) COMMENT '唯一业务事件标识索引，用于幂等控制',
  KEY `idx_receiver_is_read_create` (`receiver_id`, `is_read`, `create_time`) COMMENT '用户通知列表查询索引'
  KEY `idx_receiver_time`
    (`receiver_id`, `create_time`, `notification_id`),

KEY `idx_receiver_read`
    (`receiver_id`, `is_read`),

CONSTRAINT `chk_is_read`
    CHECK (`is_read` IN (0, 1)),

CONSTRAINT `chk_receiver_sender`
    CHECK (`receiver_id` <> `sender_id`),

CONSTRAINT `chk_type`
    CHECK (`type` IN (1, 2, 3, 4))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户通知表';