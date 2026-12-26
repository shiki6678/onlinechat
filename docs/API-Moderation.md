# 内容管理接口

所有接口沿用 Session 和统一 Result。PATCH 需要 CSRF Token。操作人、操作身份、内容归属与日志动作由后端确定。平台管理员可管理所有吧，吧主只能管理自己创建且未屏蔽的吧。兼任吧主的管理员按管理员身份记录。

## 写入

| 方法 | 路径 | 允许的身份 |
| --- | --- | --- |
| PATCH | `/admin/bar/{id}/status` | 平台管理员 |
| PATCH | `/manage/bar/{id}` | 吧主、平台管理员 |
| PATCH | `/manage/post/{id}/status` | 吧主、平台管理员 |
| PATCH | `/manage/comment/{id}/status` | 吧主、平台管理员 |

状态接口接收 JSON。屏蔽使用 `{"status":0,"reason":"重复发布"}`，恢复使用 `{"status":1}`。原因可省略，最多 500 个字符。成功返回空数据。重复请求仍校验权限，状态未变化时不修改计数或写日志。

吧资料接口接收 JSON，例如 `{"barName":"摄影","barBio":"分享摄影作品","reason":"更新介绍"}`。吧名必填，最多 10 个字符，简介最多 100 个字符。省略简介保留原值，空字符串清空简介。上传头像时改用 multipart/form-data，`profile` 部分的类型为 application/json，`avatar` 为可选图片文件，最多 2 MiB。支持 JPEG、PNG、WebP 和 GIF。OSS 上传在数据库事务外完成，资料和变更日志在同一事务内保存。

屏蔽吧不会逐条修改帖子或评论。恢复帖子只更改管理状态，不改变作者设置的隐藏状态。一级评论与回复共用接口，作者已删除的楼层不可恢复。管理一级评论只增减帖子计数，管理回复还会同步更新所属一级评论的有效回复数，保留已屏蔽的原记录。

## 分页查询

每页 20 条，`page` 从 1 开始。按创建时间、主键倒序。吧主必须提供 `barId`，管理员可以省略以查询全局。关键词最多 50 个字符，按字面匹配。列表状态筛选参数 `status` 表示管理状态。

| GET 路径 | 可用筛选条件 | 关键词匹配 |
| --- | --- | --- |
| `/admin/bars` | barId、status、keyword | 吧名 |
| `/manage/posts` | barId、postId、status、keyword | 标题和正文 |
| `/manage/comments` | barId、postId、status、keyword | 评论和回复正文 |
| `/manage/logs` | barId、actionType、keyword | 操作原因和操作人昵称 |

管理列表保留作者隐藏帖的管理信息，隐藏标题、正文及其评论正文，关键词搜索也不会匹配这些文字。作者已删除的评论不出现在管理列表。日志的 `beforeValue` 和 `afterValue` 是 JSON 字符串。操作码沿用 ModerationActionType，11 修改吧资料，12/13 屏蔽和恢复吧，23/24 屏蔽和恢复帖子，31/32 屏蔽和恢复评论。

## 验证

常规管理接口和事务测试使用同连接的 MySQL 临时表。并发测试单独启用，需测试帐号具备创建和清理独立测试库的权限。测试创建随机命名的 `test_moderation_*` 库，只复制表结构，结束时清理本次创建的库。

```powershell
mvn test "-Dtest=Moderation*Tests" "-Dverify.mysql=true"
mvn test "-Dtest=ModerationConcurrencyTests" "-Dverify.moderationConcurrency=true"
```
