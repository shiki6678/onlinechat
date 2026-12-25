-- 注册成功但未建立会话时保持 NULL，已有账号的历史时间保持不变。
ALTER TABLE `user`
    MODIFY COLUMN last_login DATETIME DEFAULT NULL COMMENT '最后成功登录时间';
