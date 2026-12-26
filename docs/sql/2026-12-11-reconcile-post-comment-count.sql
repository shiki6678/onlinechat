-- post.count 已由用户添加：INT UNSIGNED NOT NULL DEFAULT 0。
-- 本脚本不更改字段结构。请在暂停评论新增、删除和其他评论状态写入后执行，
-- 避免校准快照覆盖并发增量；执行完毕再启用带事务计数维护的新版本。
-- 仅统计未被作者删除、未被管理屏蔽的评论，包含占位楼层下的正常回复。

-- 先查看待校准的帖子及数量。
SELECT p.post_id, p.`count` AS stored_count, COALESCE(c.actual_count, 0) AS actual_count
FROM post p
LEFT JOIN (
    SELECT post_id, COUNT(*) AS actual_count
    FROM comment
    WHERE status = 1 AND moderation_status = 1
    GROUP BY post_id
) c ON c.post_id = p.post_id
WHERE NOT (p.`count` <=> COALESCE(c.actual_count, 0));

START TRANSACTION;
UPDATE post p
LEFT JOIN (
    SELECT post_id, COUNT(*) AS actual_count
    FROM comment
    WHERE status = 1 AND moderation_status = 1
    GROUP BY post_id
) c ON c.post_id = p.post_id
SET p.`count` = COALESCE(c.actual_count, 0)
WHERE NOT (p.`count` <=> COALESCE(c.actual_count, 0));
COMMIT;

-- 正常应返回0。
SELECT COUNT(*) AS mismatched_posts
FROM post p
LEFT JOIN (
    SELECT post_id, COUNT(*) AS actual_count
    FROM comment
    WHERE status = 1 AND moderation_status = 1
    GROUP BY post_id
) c ON c.post_id = p.post_id
WHERE NOT (p.`count` <=> COALESCE(c.actual_count, 0));
