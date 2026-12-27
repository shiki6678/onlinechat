-- 钧雨论坛 v1.0.0 全量表结构，仅用于已选中的空数据库。
-- 由开发库 SHOW CREATE TABLE 生成，保留字段、默认值、索引、检查约束和排序规则。
-- 不创建数据库或账号，不导入数据，不重置已有表。初始化后不要再重复执行历史迁移。
-- 使用 UTF-8 连接。数据库默认字符集 utf8mb4，默认排序规则 utf8mb4_0900_ai_ci。
SET NAMES utf8mb4;

CREATE TABLE `user` (
  `user_id` int unsigned NOT NULL AUTO_INCREMENT COMMENT '用户ID(主键自增)',
  `email` varchar(100) NOT NULL COMMENT '邮箱(唯一)',
  `username` varchar(50) NOT NULL COMMENT '用户名(唯一)',
  `password` varchar(255) NOT NULL COMMENT '密码(加密后)',
  `avatar` varchar(500) DEFAULT 'https://heavyrain.oss-cn-beijing.aliyuncs.com/buruyuanshen%40114514.png' COMMENT '头像OSS地址',
  `gender` tinyint NOT NULL DEFAULT '0' COMMENT '性别: 0-女 1-男 2-未知',
  `age` tinyint DEFAULT NULL COMMENT '年龄',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态: 0-禁用 1-正常',
  `bio` text COMMENT '个人简介(可能较长)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间(年月日时分秒)',
  `last_login` datetime DEFAULT NULL COMMENT '最后成功登录时间',
  `role` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '0普通用户，1平台管理员',
  PRIMARY KEY (`user_id`),
  UNIQUE KEY `uk_email` (`email`),
  UNIQUE KEY `uk_username` (`username`),
  CONSTRAINT `user_chk_1` CHECK (((`status` = 1) or (`status` = 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

CREATE TABLE `bar` (
  `bar_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
  `bar_name` varchar(50) NOT NULL COMMENT '名称',
  `bar_avatar` varchar(500) NOT NULL DEFAULT 'https://heavyrain.oss-cn-beijing.aliyuncs.com/bar_fault.png' COMMENT '头像',
  `bar_bio` text COMMENT '简介',
  `create_id` bigint unsigned NOT NULL COMMENT '创建者用户ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `status` tinyint unsigned NOT NULL DEFAULT '1' COMMENT '0平台屏蔽，1正常',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最后修改时间',
  PRIMARY KEY (`bar_id`),
  UNIQUE KEY `bar_name` (`bar_name`),
  KEY `idx_create_id` (`create_id`),
  CONSTRAINT `bar_chk_1` CHECK (((`status` = 1) or (`status` = 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='bar表';

CREATE TABLE `post` (
  `post_id` int unsigned NOT NULL AUTO_INCREMENT COMMENT '帖子ID',
  `bar_id` int unsigned NOT NULL COMMENT '所属吧ID',
  `author_id` int unsigned NOT NULL COMMENT '作者ID',
  `title` varchar(100) NOT NULL COMMENT '帖子标题',
  `content` text NOT NULL COMMENT '帖子正文',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态：1正常，2隐藏',
  `create_time` datetime NOT NULL DEFAULT (now()) COMMENT '发布时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后修改时间',
  `count` int unsigned NOT NULL DEFAULT '0' COMMENT '评论数',
  `like_count` int unsigned NOT NULL DEFAULT '0' COMMENT '帖子点赞数',
  `moderation_status` tinyint unsigned NOT NULL DEFAULT '1' COMMENT '1正常，0屏蔽',
  PRIMARY KEY (`post_id`),
  KEY `idx_post_bar_status_time` (`bar_id`,`status`,`create_time`,`post_id`),
  KEY `idx_post_author_status_time` (`author_id`,`status`,`create_time`,`post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='帖子表';

CREATE TABLE `comment` (
  `comment_id` int NOT NULL AUTO_INCREMENT COMMENT '评论ID',
  `post_id` int NOT NULL COMMENT '所属帖子ID',
  `author_id` int NOT NULL COMMENT '评论作者用户ID',
  `content` varchar(1000) NOT NULL COMMENT '评论正文',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '1正常，2作者已删除（保留楼层占位）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发布时间',
  `root_id` int unsigned DEFAULT NULL COMMENT '所属一级评论 ID',
  `parent_id` int unsigned DEFAULT NULL COMMENT '回复的评论id',
  `reply_user_id` int unsigned DEFAULT NULL COMMENT '回复的用户id',
  `reply_count` int unsigned NOT NULL DEFAULT '0' COMMENT '有效的二级评论数',
  `moderation_status` tinyint unsigned NOT NULL DEFAULT '1' COMMENT '1正常，0屏蔽',
  PRIMARY KEY (`comment_id`),
  KEY `idx_comment_post_status_time` (`post_id`,`status`,`create_time`,`comment_id`),
  KEY `idx_comment_post_root_status_time` (`post_id`,`root_id`,`status`,`create_time`,`comment_id`),
  CONSTRAINT `chk_comment_moderation_status` CHECK ((`moderation_status` in (0,1))),
  CONSTRAINT `chk_comment_status` CHECK ((`status` in (1,2)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='帖子评论及回复表';

CREATE TABLE `post_like` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '点赞记录ID',
  `post_id` int NOT NULL COMMENT '帖子ID',
  `user_id` int NOT NULL COMMENT '用户ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '点赞时间',
  `version` bigint NOT NULL DEFAULT '0' COMMENT '状态版本号，防乱序覆盖',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '0 未点赞，1 已点赞',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_post_user` (`post_id`,`user_id`),
  KEY `idx_user_time` (`user_id`,`create_time`),
  CONSTRAINT `chk_post_like_status` CHECK ((`status` in (0,1)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='帖子点赞关系表';

CREATE TABLE `user_follow` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '关注关系ID',
  `user_id` int unsigned NOT NULL COMMENT '发起关注的用户ID',
  `target_user_id` int unsigned NOT NULL COMMENT '被关注的用户ID',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '0 未关注，1 已关注',
  `version` bigint NOT NULL DEFAULT '0' COMMENT '当前单向关注关系的操作版本号',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_target` (`user_id`,`target_user_id`),
  KEY `idx_following` (`user_id`,`status`,`target_user_id`),
  KEY `idx_followers` (`target_user_id`,`status`,`user_id`),
  CONSTRAINT `chk_follow_not_self` CHECK ((`user_id` <> `target_user_id`)),
  CONSTRAINT `chk_follow_status` CHECK ((`status` in (0,1))),
  CONSTRAINT `chk_follow_version` CHECK ((`version` >= 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户单向关注关系表';

CREATE TABLE `bar_follow` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` int unsigned NOT NULL,
  `bar_id` bigint unsigned NOT NULL,
  `status` tinyint NOT NULL COMMENT '1 关注，0 取消，保留版本防止旧请求覆盖',
  `version` bigint NOT NULL,
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_bar` (`user_id`,`bar_id`),
  KEY `idx_following` (`user_id`,`status`,`update_time`,`id`),
  KEY `idx_followers` (`bar_id`,`status`),
  CONSTRAINT `chk_bar_follow_status` CHECK ((`status` in (0,1))),
  CONSTRAINT `chk_bar_follow_version` CHECK ((`version` > 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='吧关注关系';

CREATE TABLE `notifications` (
  `notification_id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '通知主键',
  `receiver_id` int unsigned NOT NULL COMMENT '接收通知的用户',
  `sender_id` int unsigned NOT NULL COMMENT '触发通知的用户',
  `type` tinyint unsigned NOT NULL COMMENT '通知类型',
  `post_id` int unsigned DEFAULT NULL COMMENT '关联帖子 ID',
  `comment_id` int DEFAULT NULL COMMENT '触发通知的评论 ID',
  `root_id` int DEFAULT NULL COMMENT '所属一级评论 ID',
  `is_read` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '0 未读，1 已读',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '通知创建时间',
  `read_time` datetime(3) DEFAULT NULL COMMENT '首次阅读时间',
  `event_key` varchar(100) NOT NULL COMMENT '唯一业务事件标识',
  PRIMARY KEY (`notification_id`),
  UNIQUE KEY `uk_event_key` (`event_key`) COMMENT '唯一业务事件标识索引，用于幂等控制',
  KEY `idx_receiver_is_read_create` (`receiver_id`,`is_read`,`create_time`) COMMENT '用户通知列表查询索引',
  KEY `idx_receiver_time` (`receiver_id`,`create_time`,`notification_id`),
  CONSTRAINT `chk_is_read` CHECK ((`is_read` in (0,1))),
  CONSTRAINT `chk_receiver_sender` CHECK ((`receiver_id` <> `sender_id`)),
  CONSTRAINT `chk_type` CHECK ((`type` in (1,2,3,4)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户通知表';

CREATE TABLE `bar_blacklist` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `bar_id` bigint unsigned NOT NULL COMMENT '所属吧ID',
  `user_id` int unsigned NOT NULL COMMENT '被管理用户ID',
  `status` tinyint unsigned NOT NULL COMMENT '0禁止访问本吧，1已解除限制',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次加入时间',
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后变更时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bar_user` (`bar_id`,`user_id`),
  KEY `idx_blacklist_bar_status_time` (`bar_id`,`status`,`update_time`,`id`),
  KEY `idx_blacklist_user_status_bar` (`user_id`,`status`,`bar_id`),
  CONSTRAINT `chk_bar_blacklist_status` CHECK ((`status` in (0,1)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='吧内用户访问限制';

CREATE TABLE `moderation_log` (
  `log_id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `operator_id` int unsigned NOT NULL COMMENT '操作人用户ID',
  `operator_role` tinyint unsigned NOT NULL COMMENT '操作身份：1吧主，2平台管理员',
  `target_type` tinyint unsigned NOT NULL COMMENT '1用户，2吧，3帖子，4评论及回复',
  `target_id` bigint unsigned NOT NULL COMMENT '操作对象ID',
  `bar_id` bigint unsigned DEFAULT NULL COMMENT '所属吧ID，全局用户操作为空',
  `action_type` tinyint unsigned NOT NULL COMMENT '1全局封禁，2全局解封，3加入吧黑名单，4移出吧黑名单，5强制下线，11修改吧资料，12屏蔽吧，13恢复吧，23屏蔽帖子，24恢复帖子，31屏蔽评论，32恢复评论',
  `before_value` json DEFAULT NULL COMMENT '操作前相关字段',
  `after_value` json DEFAULT NULL COMMENT '操作后相关字段',
  `reason` varchar(500) DEFAULT NULL COMMENT '管理原因',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
  PRIMARY KEY (`log_id`),
  KEY `idx_log_bar_time` (`bar_id`,`create_time`,`log_id`),
  KEY `idx_log_operator_time` (`operator_id`,`create_time`,`log_id`),
  KEY `idx_log_target_time` (`target_type`,`target_id`,`create_time`,`log_id`),
  KEY `idx_log_time` (`create_time`,`log_id`),
  CONSTRAINT `chk_log_operator_role` CHECK ((`operator_role` in (1,2))),
  CONSTRAINT `chk_log_scope_v2` CHECK ((((`action_type` in (1,2,5)) and (`bar_id` is null)) or ((`action_type` not in (1,2,5)) and (`bar_id` is not null)))),
  CONSTRAINT `chk_log_target_action_v2` CHECK ((((`target_type` = 1) and (`action_type` in (1,2,3,4,5))) or ((`target_type` = 2) and (`action_type` in (11,12,13))) or ((`target_type` = 3) and (`action_type` in (23,24))) or ((`target_type` = 4) and (`action_type` in (31,32)))))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台管理员与吧主管理操作日志';
