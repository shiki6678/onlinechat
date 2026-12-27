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
| `/admin/users` | userId、status、role、keyword | 用户昵称 |
| `/manage/posts` | barId、postId、status、keyword | 标题和正文 |
| `/manage/comments` | barId、postId、status、keyword | 评论和回复正文 |
| `/manage/logs` | barId、actionType、keyword | 操作原因和操作人昵称 |

管理列表保留作者隐藏帖的管理信息，隐藏标题、正文及其评论正文，关键词搜索也不会匹配这些文字。作者已删除的评论不出现在管理列表。日志的 `beforeValue` 和 `afterValue` 是 JSON 字符串。操作码沿用 ModerationActionType，11 修改吧资料，12/13 屏蔽和恢复吧，23/24 屏蔽和恢复帖子，31/32 屏蔽和恢复评论。

## 吧黑名单

- `GET /manage/blacklist?barId=7&page=1&keyword=昵称` 分页查看当前受限用户。只有管理员可以省略 barId 查看全站。
- `PATCH /manage/bar/7/blacklist/3` 使用状态接口相同的请求体，0 限制访问，1 解除。操作码 3 和 4。不能限制本吧吧主、操作人或平台管理员。重复操作不重复记日志。
- 以 MySQL 为准，事务提交后同步 Redis，仅缓存拒绝结果一分钟。Redis 故障时读请求回查数据库，解封后旧缓存最迟一分钟过期。写请求通过数据库校验。限制针对登录账号，访客仍可访问公开内容。

## 全局账号管理

仅平台管理员可以查询用户管理列表和操作普通账号，包括兼任吧主的普通账号。不能操作自己或其他平台管理员。封禁不修改帖子、评论、吧的状态及吧主归属。

列表中 `role` 为 0 普通用户、1 管理员，`status` 为 0 封禁、1 正常。每条返回 userId、username、avatar、maskedEmail、status、role、createTime、lastLogin 和 canBan、canUnban、canForceLogout。写接口重新校验操作人与目标账号。

| 请求 | 请求体 | 行为 |
| --- | --- | --- |
| `PATCH /admin/user/{userId}/status` | `{"status":0,"reason":"违规"}` | 封禁并清理所有设备的登录会话，日志动作 1 |
| `PATCH /admin/user/{userId}/status` | `{"status":1}` | 解封后需要重新登录，日志动作 2 |
| `POST /admin/user/{userId}/force-logout` | 可省略或传 `{"reason":"账号保护"}` | 仅正常账号，清理已有会话，允许立即重新登录，日志动作 5 |

写请求携带 CSRF Token，reason 可选，最长 500 字。成功响应的 data 包含 status、sessionCount、revokedCount、cleanupComplete。重复设置同一状态或对离线账号执行下线不重复写日志。全局日志 barId 为空，动作 5 记录请求清理的会话数，实际结果以接口响应为准。接口和管理日志都不返回会话标识。

### 部署和失败处理

1. 在已有管理日志表上执行一次 `docs/sql/add-force-logout.sql`。用户表无需变更。所有实例统一切换到 `onlinechat:session:indexed`，旧会话自然过期，用户需重新登录。避免新旧实例同时提供登录服务。
2. 登录建会话和管理操作锁定同一用户行。登录时复核状态与角色并立即写入 Spring Session 用户索引。管理操作在锁内读取会话快照，状态和日志同一事务提交，回滚不清会话。索引读取失败时操作失败，可在 Redis 恢复后重试。
3. 提交后按快照逐个删除会话，每个失败时重试一次。若 `cleanupComplete=false`，管理员应重试原操作。重复封禁会再次清理，解封时若仍有旧会话则返回 409 和 `SESSION_CLEANUP_REQUIRED`。独立强制下线重试会重新获取当时在线的设备。
4. 未增加会话版本字段或逐请求校验过滤器。正在执行的请求不会被中断。若提交后进程中断或清理失败，残留会话仍可能可用，需重试清理。已有 `/auth/me` 会检查账号状态。已失效的 Cookie 访问受保护资源返回 401，仍有效的会话提交错误 CSRF Token 返回 403。

## 验证

常规管理接口和事务测试使用同连接的 MySQL 临时表。并发测试单独启用，需测试帐号具备创建和清理独立测试库的权限。测试创建随机命名的 `test_moderation_*` 库，只复制表结构，结束时清理本次创建的库。

```powershell
mvn test "-Dtest=Moderation*Tests" "-Dverify.mysql=true"
mvn test "-Dtest=ModerationConcurrencyTests" "-Dverify.moderationConcurrency=true"
mvn test "-Dtest=AuthMeTests,IndexedSessionTests" "-Dverify.sessions=true"
```
