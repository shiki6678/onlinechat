# 帖子详情可见性、隐藏、恢复公开与永久删除

## 状态与读取范围

`post.status` 保存作者选择的公开范围，`post.moderation_status` 和 `bar.status` 分别表示帖子与吧的管理状态。管理状态为 1 表示正常，0 表示屏蔽。普通接口对管理员和吧主同样执行下表规则。

| 状态 | 游客和非作者 GET 详情 | 作者 GET 详情 | 首页、吧内和搜索 |
| --- | --- | --- | --- |
| 吧和帖子正常，作者公开（status=1） | 200 | 200 | 展示 |
| 吧和帖子正常，作者隐藏（status=2） | 404 | 200 | 不展示 |
| 帖子被屏蔽 | 404 | 404 | 不展示 |
| 吧被屏蔽或不存在 | 404 | 404 | 吧内列表返回 404，其他列表不展示 |
| 作者状态未知或为空 | 404 | 404 | 不展示 |

上表假设访问者没有被该吧限制。已登录的受限账号无法读取正常帖的详情，也不能通过搜索、主页、点赞列表或消息目标获取其内容。直接访问正常帖详情返回 403，跨吧列表在分页前排除受限吧。详见[吧黑名单](API-Moderation.md#吧黑名单)。

个人主页、我的点赞、评论读取和通知目标按当前访问者能否查看帖子详情判断。隐藏帖仅作者可读，不能新增评论、点赞或取消点赞。通知还会校验接收者和关联评论。目标不可用时保留通知及已读状态，不返回跳转参数或内容。

当帖子和吧同时被屏蔽时，只解除其中一处不会恢复访问。两处都解封后仍保留原有作者状态、点赞关系和评论。作者只能在帖子与吧均正常时编辑、隐藏、恢复或永久删除。写操作在事务中对吧加共享锁，以下 SQL 展示帖子行的写入条件。

本人判定来自 `@AuthenticationPrincipal LoginUser` 的 ID 与帖子 authorId 的值相等比较，不接受查询参数指定当前访问者。查询允许游客经过安全过滤链，含身份相关结果的响应沿用 `Cache-Control: no-store`。

`GET /post/{postId}` 保留正文、作者等已有字段，并返回整数 status，以及布尔值 canHide、canRestore、canDelete。三个权限分别处理，不从某个权限推断另一个。屏蔽和其他状态仍然不会返回详情。

| 访问场景 | canHide | canRestore | canDelete |
| --- | --- | --- | --- |
| 作者查看公开帖（作者记录存在且账号正常） | true | false | true |
| 作者查看隐藏帖（作者记录存在且账号正常） | false | true | true |
| 游客或他人查看公开帖 | false | false | false |

## 隐藏操作

```http
PATCH /post/12
```

无请求体，需要 Session 和 CSRF。Controller 仅接收 postId、会话身份并调用 `PostService.hidePost`；Service 校验参数、帖子存在且正常、访问者等于作者，再执行条件更新：

```sql
UPDATE post
SET status = 2
WHERE post_id = ? AND author_id = ? AND status = 1 AND moderation_status = 1;
```

MyBatis-Plus 使用 `update(null, wrapper)`，不回写整条实体；检查影响行数为 1，避免并发状态变化被覆盖或误报成功。保持原有错误约定：未登录 401（缺少 CSRF 也可能先返回 403），非作者 403 NO_PERMISSION，不存在/不可见/已隐藏返回 404 POST_NOT_FOUND，条件更新未成功返回 500 UPDATE_FAILED。

成功响应为 `{code: 1, msg: "success", data: null}`。帖子行与正文继续保留，作者可重新读取详情；吧内公开列表和他人主页不会显示该帖子，作者主页的 1/2 范围继续包含它。

## 恢复公开操作

```http
PATCH /post/12/restore
```

无请求体，需要 Session 和 CSRF。Controller 只接收 postId、会话身份并调用 `PostService.restorePost`，不接受前端决定作者身份或目标状态。Service 校验参数、记录存在且状态允许操作、当前用户为作者，且帖子确实处于隐藏状态，再执行：

```sql
UPDATE post
SET status = 1
WHERE post_id = ? AND author_id = ? AND status = 2 AND moderation_status = 1;
```

使用 `update(null, wrapper)` 只更新状态，要求影响行数为1。成功返回 `{code: 1, msg: "success", data: null}`；正文及其他字段保留，游客/他人随后可以读取详情和公开列表。作者重新查询详情时 canHide=true、canRestore=false、canDelete=true。

| HTTP | errorCode | 情况 |
| --- | --- | --- |
| 400 | VALIDATION_FAILED / REQUEST_INVALID | ID 非法、非整数或超出 Integer 范围 |
| 401 | AUTH_REQUIRED | 没有有效登录身份；缺少 CSRF 也可能先被过滤为403 |
| 403 | CSRF_INVALID / NO_PERMISSION | 凭证不正确或不是作者 |
| 404 | POST_NOT_FOUND | 记录缺失、管理员屏蔽或其他不可见状态 |
| 409 | POST_STATE_CONFLICT | 已经公开，或条件更新时状态/记录发生变化，需刷新后重试 |
| 500 | UPDATE_FAILED 等 | 非预期的更新结果或数据库错误 |

恢复公开只改变作者状态。如果校验后帖子被屏蔽或删除，条件更新不再匹配，接口返回冲突。重复恢复不会更新记录。

## 永久删除操作

```http
DELETE /post/12
```

无请求体，需要 Session 和 CSRF。`PostService.deletePost` 校验帖子 ID、会话身份、帖子存在及作者归属，再执行：

```sql
DELETE FROM post WHERE post_id = ? AND author_id = ?
  AND status IN (1, 2) AND moderation_status = 1;
```

使用 `PostMapper.delete(wrapper)`，当前实体和配置未启用逻辑删除，因此直接移除对应行，不写任何删除状态。删除按作者归属校验，不依赖前端权限字段或请求中的 authorId；不返回被删正文，也不扩大屏蔽帖的读取范围。仅删除指定帖子，不批量删除同作者的其他帖子，不批量清理历史数据。

成功必须影响 1 行。帖子不存在或已经被并发删除返回 404 POST_NOT_FOUND；非作者 403 NO_PERMISSION；未登录与 CSRF 失败沿用安全过滤链；非法参数 400；异常的影响行数返回 500 DELETE_POST_FAILED。操作失败不回退为隐藏、不伪造成功。

成功返回 `{code: 1, msg: "success", data: null}`，后续任意身份查询该详情均为 404，列表也不能再次查询到已移除行。不增加回收站或缓冲期；恢复公开仅适用于仍然存在的隐藏帖，不能恢复永久删除记录。

## 前端配套

旧删除 API/组件/composable 更名为 hidePost、HidePostDialog、useHidePost。入口、确认、进行状态及提示均使用“隐藏”；成功后留在当前详情并重新读取状态，显示“已隐藏 · 仅你可见”。详情刷新失败只重试 GET，不重发 PATCH。

PATCH 返回 404 时重新读取：此前已隐藏的帖子仍对作者可见，真正缺失/屏蔽则走详情 404。退出、换号、目标变化及身份版本变化使旧请求失效，不恢复旧隐藏正文。

永久删除使用独立的 deletePost、useDeletePost 和 DeletePostDialog，明确提示“无法恢复”；公开帖可隐藏或永久删除，隐藏帖仍可永久删除。两种操作互斥，删除成功后返回所属吧并重新查询列表；返回失败只重试导航，不再次删除。DELETE 的 CSRF 失败也不自动重放写请求。

恢复公开使用 restorePost、useRestorePost 和 RestorePostDialog。仅确认登录的作者且隐藏详情 canRestore=true 时启用，确认框说明所有用户都可以查看；成功后原地 GET 最新详情及权限，允许再次隐藏。恢复、隐藏和永久删除互斥；刷新失败只重试 GET，409 只查询最新状态，不自动重放 PATCH。返回吧/主页时列表重新挂载查询。账号、目标和路由变化使旧恢复响应失效，等待 CSRF 时的变化会取消未发送请求。

## 跨入口回归

在后端项目目录运行以下命令。测试使用 MySQL 连接级临时表和随机前缀的 Redis 键，需要开发环境的数据库连接配置及本机 Redis。

```powershell
mvn test "-Dverify.likes=true" "-Dtest=PostLikeIntegrationTests"
```

`VisibilityRegression` 对同一篇帖子检查首页两种排序、搜索、吧内列表、个人主页、我的点赞、详情、评论和消息目标，并验证先后解除两层屏蔽后只有作者可以恢复公开。

## 历史验证记录

永久删除阶段的 `PostVisibilityTests` 从20项扩展到32项，通过真实 Controller、Service 和安全链配合内存 Mapper，补充物理移除、指定帖子/作者范围、权限、参数/CSRF、重复/并发删除与后续详情404；当时7个后端测试类共93项通过。未更改依赖，沿用 JDK 25 的现有 Mockito agent 预加载方式。

前端隐藏套件 18 组、永久删除套件 20 组，全部 12 套测试及构建通过。测试使用隔离内存数据或模拟 HTTP，不修改真实数据库；真实 MySQL 和浏览器隐藏/永久删除联调尚未执行。

恢复公开阶段在 `PostVisibilityTests` 新增14项回归，覆盖作者与非作者、Session/CSRF、公开/隐藏/屏蔽等状态、权限标记、条件更新范围、并发屏蔽、重复请求、参数校验及正文保留。该类46项及全部7个后端测试类共107项通过，失败/错误为0，差异检查通过。验证使用真实 Controller、Service、安全过滤链和隔离内存 Mapper，不修改真实帖子；新增接口的实际 MySQL 写入和浏览器流程尚未验收。

前端接入新增21组恢复公开场景，全部14套测试及构建通过；差异检查包含新文件。覆盖权限与确认、CSRF、三操作互斥、反复隐藏/恢复、状态冲突只读刷新、成功后只重试查询及身份/路由变化保护。使用模拟响应，不执行真实数据库写入。
