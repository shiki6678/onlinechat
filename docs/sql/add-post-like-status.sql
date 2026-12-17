-- 仅适用于尚无历史点赞记录且缺少 status 列的 post_like 表。
ALTER TABLE post_like
    ADD COLUMN status TINYINT NOT NULL DEFAULT 0 COMMENT '0 未点赞，1 已点赞',
    ADD CONSTRAINT chk_post_like_status CHECK (status IN (0, 1));
